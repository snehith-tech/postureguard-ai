package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.*
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun LandingScreen(
    onGetStarted: () -> Unit,
    onSignIn: () -> Unit
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    LiquidGlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .testTag("landing_screen"),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Top Frosted Brand Header
            LiquidGlassCard(
                cornerRadius = 20.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LiquidGlassIconBadge(
                            icon = Icons.Default.HealthAndSafety,
                            contentDescription = "PostureGuard logo",
                            size = 38.dp,
                            iconSize = 20.dp
                        )
                        Column {
                            Text(
                                text = "PostureGuard",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "AI Ergonomics & RSI Care",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    TextButton(
                        onClick = onSignIn,
                        modifier = Modifier.testTag("landing_sign_in_button")
                    ) {
                        Text(
                            text = "Sign In",
                            fontWeight = FontWeight.Bold,
                            color = PrimaryPurple
                        )
                    }
                }
            }

            // Hero Card with 3D Liquid Glass Posture Illustration
            LiquidGlassCard(
                cornerRadius = 28.dp,
                highlightColor = PrimaryPurple,
                contentPadding = PaddingValues(22.dp)
            ) {
                RiskPillBadge(
                    label = "AI BIOMECHANICAL ERGONOMICS",
                    color = PrimaryPurple
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Your Posture. Your Health. Our Intelligence.",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Real-time AI pose analysis, proactive Repetitive Strain Injury (RSI) risk screening, and personalized micro-break recovery—engineered for modern desk professionals.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(18.dp))

                // 3D Liquid Glass Hero Visual
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(215.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(LightLavender, SoftLavender)
                            )
                        )
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_posture),
                        contentDescription = "3D Liquid Glass human posture and glowing cervical spine alignment illustration",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassPrimaryButton(
                        text = "Get Started",
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        onClick = onGetStarted,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("landing_get_started_button")
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                scrollState.animateScrollTo(780)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .heightIn(min = 50.dp)
                            .testTag("landing_explore_features_button")
                    ) {
                        Text(
                            text = "Explore Features",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Feature Cards Section
            Text(
                text = "Clinical-Grade Capabilities",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FeatureGlassRow(
                    icon = Icons.Default.CenterFocusStrong,
                    title = "Live AI Posture Detection",
                    description = "Tracks cervical neck tilt, spinal slouching, and shoulder asymmetry in real time via camera & MediaPipe Pose sync.",
                    accent = PrimaryPurple
                )
                FeatureGlassRow(
                    icon = Icons.Default.Shield,
                    title = "Transparent RSI Risk Screening",
                    description = "Evaluates repetitive typing, wrist alignment, break intervals, and discomfort into clear Low/Moderate/High risk scores.",
                    accent = PostureWarningAmber
                )
                FeatureGlassRow(
                    icon = Icons.Default.SelfImprovement,
                    title = "Guided Recovery Exercises",
                    description = "7 targeted neck, shoulder, wrist flexor/extensor, back, and 20-20-20 eye stretches with live countdown timers.",
                    accent = PostureGoodGreen
                )
                FeatureGlassRow(
                    icon = Icons.Default.Assessment,
                    title = "Analytics & Downloadable PDF",
                    description = "Track daily, weekly, and monthly ergonomic trends and export formatted PDF health reports anytime.",
                    accent = DeepPurple
                )
            }

            // How It Works Section
            LiquidGlassCard(cornerRadius = 24.dp) {
                Text(
                    text = "How It Works",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(14.dp))
                HowItWorksStep("01", "Create Your Profile", "Set your daily ergonomic posture goals and preferred break reminder cadence.")
                Spacer(modifier = Modifier.height(12.dp))
                HowItWorksStep("02", "Monitor & Screen", "Run live camera posture monitoring or complete the 6-factor RSI risk screening.")
                Spacer(modifier = Modifier.height(12.dp))
                HowItWorksStep("03", "Correct & Recover", "Receive instant high-RSI alerts, follow guided desk stretches, and review PDF reports.")
            }

            // Benefits Section
            LiquidGlassCard(
                cornerRadius = 24.dp,
                highlightColor = PostureGoodGreen
            ) {
                Text(
                    text = "Why Teams Choose PostureGuard",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))
                BenefitItem("Reduces forward-head and carpal tunnel strain before pain escalates.")
                BenefitItem("Privacy-first architecture: personal logs stored locally with transparent sync controls.")
                BenefitItem("Built-in ergonomic alerts with non-intrusive cooldown throttling.")
                Spacer(modifier = Modifier.height(14.dp))
                LiquidGlassPrimaryButton(
                    text = "Create Free Account",
                    icon = Icons.Default.PersonAdd,
                    onClick = onGetStarted,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "PostureGuard AI • Ergonomic Wellness & RSI Prevention",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Preventive screening software — not a substitute for clinical medical diagnosis.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun FeatureGlassRow(
    icon: ImageVector,
    title: String,
    description: String,
    accent: androidx.compose.ui.graphics.Color
) {
    LiquidGlassCard(cornerRadius = 20.dp, contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            LiquidGlassIconBadge(icon = icon, contentDescription = null, tint = accent)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HowItWorksStep(number: String, title: String, subtitle: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = PrimaryPurple.copy(alpha = 0.16f)
        ) {
            Text(
                text = number,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = PrimaryPurple
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BenefitItem(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = PostureGoodGreen,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
