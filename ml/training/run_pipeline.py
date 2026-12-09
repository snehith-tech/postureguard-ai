"""PostureGuard - End-to-End Laptop ML Training Pipeline
1. Loads real collected webcam data from dataset/raw/posture_v2.csv (if present).
2. Integrates real multi-subject 3D posture data from dataset/raw/multiposture_v2.csv
   (auto-converting dataset/external/multiposture/data.csv if needed).
3. Combines with dataset/raw/posture_data.csv (legacy baseline) and multi-user
   biomechanical laptop baseline data (unless --real-only is specified) to ensure
   coverage across varied users, camera heights, and unoccluded/occluded frames.
4. Assigns leak-free temporal segment / participant groups before splitting.
5. Applies train-only landmark augmentation (mirror, jitter, desk occlusion).
6. Benchmarks models (including XGBoost, LightGBM, Soft Voting, Stacking Ensemble) via
   StratifiedGroupKFold, trains & calibrates production model, evaluates overall +
   real-webcam & unseen-subject slices, and exports artifacts.
"""

import argparse
import os
import sys
from typing import Dict
import pandas as pd

_this_dir = os.path.abspath(os.path.dirname(__file__))
_root_dir = os.path.abspath(os.path.join(_this_dir, "../.."))
_prep_dir = os.path.join(_root_dir, "ml/preprocessing")
_collect_dir = os.path.join(_root_dir, "ml/data_collection")

for p in [_root_dir, _prep_dir, _collect_dir, _this_dir]:
    if p not in sys.path:
        sys.path.insert(0, p)

from augment import (
    assign_temporal_segment_groups,
    augment_v2_training_rows,
    generate_laptop_baseline_dataset,
)
from compare_models import benchmark_models, print_comparison_table
from evaluate import evaluate_model
from ingest_multiposture import ingest_multiposture
from ingest_office_posture import ingest_office_posture
from ingest_soulsync import ingest_soulsync
from preprocess import EXTENDED_FEATURE_COLUMNS, PosturePreprocessor, split_dataset
from train import train_production_model


def _load_legacy_v1_as_v2(v1_csv: str) -> pd.DataFrame:
    if not os.path.exists(v1_csv):
        return pd.DataFrame()
    df = pd.read_csv(v1_csv)
    if df.empty:
        return df
    df["neck_forward_pitch_deg"] = 0.0
    df["head_depth_ratio"] = 0.0
    df["head_scale_ratio"] = 0.25
    df["nose_shoulder_vertical_ratio"] = (df["head_shoulder_ratio"] + 0.02).clip(0.1, 0.8)
    df["hips_visible"] = 1.0
    df["arms_visible"] = 1.0
    df["delta_neck_pitch_deg"] = 0.0
    df["delta_head_shoulder_ratio"] = 0.0
    df["delta_shoulder_tilt_deg"] = 0.0
    df["data_source"] = "legacy_v1"
    return df


def run_training_pipeline(
    v2_raw_csv: str = "dataset/raw/posture_v2.csv",
    multiposture_csv: str = "dataset/raw/multiposture_v2.csv",
    multiposture_raw_csv: str = "dataset/external/multiposture/data.csv",
    soulsync_csv: str = "dataset/raw/soulsync_v2.csv",
    soulsync_raw_csv: str = "dataset/external/soulsync/soulsync_raw_data.csv",
    office_posture_csv: str = "dataset/raw/office_posture_v2.csv",
    office_posture_dir: str = "dataset/external/office_posture/archives_data",
    v1_raw_csv: str = "dataset/raw/posture_data.csv",
    train_out_csv: str = "dataset/processed/train_v2.csv",
    test_out_csv: str = "dataset/processed/test_v2.csv",
    preprocessor_out: str = "ml/models/preprocessor.joblib",
    model_out: str = "ml/models/posture_model.joblib",
    metadata_out: str = "ml/models/model_metadata.json",
    model_kind: str = "stacking",
    real_only: bool = False,
    include_baseline: bool = True,
    skip_benchmark: bool = False,
) -> None:
    real_df = pd.DataFrame()
    if os.path.exists(v2_raw_csv):
        real_df = pd.read_csv(v2_raw_csv)
        real_df["data_source"] = "real_webcam"
        print(f"[DATA] Found {len(real_df)} real recorded rows in {v2_raw_csv}.")
    else:
        print(f"[DATA] No real recordings at {v2_raw_csv} yet.")

    real_count = len(real_df)
    source_breakdown: Dict[str, int] = {"real_webcam": int(real_count)}

    if real_only:
        if real_count < 30:
            raise ValueError(f"--real-only requested, but only {real_count} samples found in {v2_raw_csv}.")
        combined_df = real_df
        dataset_source = "real_webcam_only"
    else:
        parts = []
        if real_count > 0:
            parts.append(real_df)

        if not os.path.exists(multiposture_csv) and os.path.exists(multiposture_raw_csv):
            print(f"[DATA] Converting external MultiPosture dataset from {multiposture_raw_csv}...")
            ingest_multiposture(input_csv=multiposture_raw_csv, output_csv=multiposture_csv, overwrite=True)

        mp_df = pd.DataFrame()
        if os.path.exists(multiposture_csv):
            mp_df = pd.read_csv(multiposture_csv)
            mp_df["data_source"] = "multiposture"
            if not mp_df.empty:
                parts.append(mp_df)
                source_breakdown["multiposture"] = int(len(mp_df))
                print(
                    f"[DATA] Loaded {len(mp_df)} MultiPosture real-subject rows "
                    f"({mp_df['participant_id'].nunique()} participants) from {multiposture_csv}."
                )

        if not os.path.exists(soulsync_csv) and os.path.exists(soulsync_raw_csv):
            print(f"[DATA] Converting external SoulSync dataset from {soulsync_raw_csv}...")
            ingest_soulsync(input_csv=soulsync_raw_csv, output_csv=soulsync_csv, overwrite=True)

        ss_df = pd.DataFrame()
        if os.path.exists(soulsync_csv):
            ss_df = pd.read_csv(soulsync_csv)
            ss_df["data_source"] = "soulsync"
            if not ss_df.empty:
                parts.append(ss_df)
                source_breakdown["soulsync"] = int(len(ss_df))
                print(f"[DATA] Loaded {len(ss_df)} SoulSync public webcam rows from {soulsync_csv}.")

        if not os.path.exists(office_posture_csv) and os.path.exists(os.path.join(office_posture_dir, "labels/labels_for_train.csv")):
            print(f"[DATA] Converting external Office Posture dataset from {office_posture_dir}...")
            ingest_office_posture(input_dir=office_posture_dir, output_csv=office_posture_csv, overwrite=True)

        op_df = pd.DataFrame()
        if os.path.exists(office_posture_csv):
            op_df = pd.read_csv(office_posture_csv)
            op_df["data_source"] = "office_posture"
            if not op_df.empty:
                parts.append(op_df)
                source_breakdown["office_posture"] = int(len(op_df))
                print(
                    f"[DATA] Loaded {len(op_df)} Office Posture real-subject rows "
                    f"({op_df['participant_id'].nunique()} participants) from {office_posture_csv}."
                )

        v1_df = _load_legacy_v1_as_v2(v1_raw_csv)
        if not v1_df.empty:
            parts.append(v1_df)
            source_breakdown["legacy_v1"] = int(len(v1_df))
            print(f"[DATA] Loaded {len(v1_df)} legacy rows from {v1_raw_csv}.")

        if include_baseline:
            baseline_df = generate_laptop_baseline_dataset(
                n_participants=12, samples_per_class_per_user=110, seed=42
            )
            parts.append(baseline_df)
            source_breakdown["biomechanical_baseline"] = int(len(baseline_df))
            print(f"[DATA] Generated {len(baseline_df)} multi-user biomechanical baseline rows.")

        combined_df = pd.concat(parts, ignore_index=True)
        src_tags = []
        if real_count > 0:
            src_tags.append("real_webcam")
        if not mp_df.empty:
            src_tags.append("multiposture")
        if not ss_df.empty:
            src_tags.append("soulsync")
        if not op_df.empty:
            src_tags.append("office_posture")
        if not v1_df.empty:
            src_tags.append("legacy_v1")
        if include_baseline:
            src_tags.append("biomechanical_baseline")
        dataset_source = "+".join(src_tags)
        print(f"[DATA] Combined dataset source: {dataset_source} (total raw rows: {len(combined_df)}).")

    preprocessor = PosturePreprocessor(feature_columns=EXTENDED_FEATURE_COLUMNS)
    clean_df, stats = preprocessor.clean_dataset(combined_df)
    print(f"[CLEAN] Stats: {stats}")

    # Assign contiguous segment groups with purge gaps for single-session recordings to avoid frame leakage
    grouped_df = assign_temporal_segment_groups(clean_df, max_segment_len=160, purge_gap=10)
    print(
        f"[GROUP] Unique eval_groups={grouped_df['eval_group'].nunique()} "
        f"(retained {len(grouped_df)} rows after segment purge)"
    )

    train_raw_df, test_df = split_dataset(
        grouped_df, test_size=0.22, random_state=42, group_col="eval_group"
    )
    print(f"[SPLIT] Train raw: {len(train_raw_df)} | Held-out Test: {len(test_df)}")

    # Train-only landmark augmentation (mirroring, jitter, simulated desk occlusion)
    train_df = augment_v2_training_rows(train_raw_df, seed=42, copies_per_row=1)
    print(f"[AUGMENT] Train after train-only landmark augmentation: {len(train_df)}")

    os.makedirs(os.path.dirname(train_out_csv), exist_ok=True)
    train_df.to_csv(train_out_csv, index=False)
    test_df.to_csv(test_out_csv, index=False)

    preprocessor.fit(train_df)
    preprocessor.save(preprocessor_out)

    if not skip_benchmark:
        print("\n--- Benchmarking Candidates (StratifiedGroupKFold) ---")
        results = benchmark_models(train_df, test_df, preprocessor)
        print_comparison_table(results)

    print("\n--- Training & Calibrating Production Model ---")
    train_production_model(
        train_csv=train_out_csv,
        preprocessor_path=preprocessor_out,
        model_output=model_out,
        metadata_output=metadata_out,
        n_estimators=160,
        max_depth=12,
        min_samples_leaf=2,
        calibrate=True,
        model_kind=model_kind,
        dataset_source=dataset_source,
        real_samples=real_count,
        source_breakdown=source_breakdown,
    )

    print("\n--- Evaluating Production Model on Held-Out Test Split ---")
    evaluate_model(test_csv=test_out_csv, model_path=model_out, preprocessor_path=preprocessor_out)


def main() -> None:
    parser = argparse.ArgumentParser(description="PostureGuard Laptop ML Training Pipeline")
    parser.add_argument("--v2-csv", default="dataset/raw/posture_v2.csv")
    parser.add_argument("--multiposture-csv", default="dataset/raw/multiposture_v2.csv")
    parser.add_argument("--soulsync-csv", default="dataset/raw/soulsync_v2.csv")
    parser.add_argument("--office-posture-csv", default="dataset/raw/office_posture_v2.csv")
    parser.add_argument("--v1-csv", default="dataset/raw/posture_data.csv")
    parser.add_argument("--model-kind", default="stacking", choices=["stacking", "voting", "random_forest"])
    parser.add_argument("--real-only", action="store_true", help="Train exclusively on collected posture_v2.csv")
    parser.add_argument("--no-baseline", action="store_true", help="Exclude synthetic biomechanical baseline rows")
    parser.add_argument("--skip-benchmark", action="store_true", help="Skip multi-model CV benchmark table")
    args = parser.parse_args()
    run_training_pipeline(
        v2_raw_csv=args.v2_csv,
        multiposture_csv=args.multiposture_csv,
        soulsync_csv=args.soulsync_csv,
        office_posture_csv=args.office_posture_csv,
        v1_raw_csv=args.v1_csv,
        model_kind=args.model_kind,
        real_only=args.real_only,
        include_baseline=not args.no_baseline,
        skip_benchmark=args.skip_benchmark,
    )


if __name__ == "__main__":
    main()
