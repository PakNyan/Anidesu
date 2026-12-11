package id.shisen.app.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.shisen.app.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AnidesuBootOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalShisenColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val goldColor = ext.goldAccent
    val bgColor = MaterialTheme.colorScheme.background

    val emblemScale = remember { Animatable(0.55f) }
    val emblemAlpha = remember { Animatable(0f) }
    val arcProgress = remember { Animatable(0f) }
    val arcRotation = remember { Animatable(-65f) }
    val textAlpha = remember { Animatable(0f) }
    val textOffsetY = remember { Animatable(18f) }
    val lineProgress = remember { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch {
            emblemAlpha.animateTo(1f, animationSpec = tween(240))
        }
        launch {
            emblemScale.animateTo(
                1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
        launch {
            arcProgress.animateTo(1f, animationSpec = tween(780, easing = FastOutSlowInEasing))
        }
        launch {
            arcRotation.animateTo(295f, animationSpec = tween(1050, easing = FastOutSlowInEasing))
        }
        launch {
            delay(180L)
            launch { textAlpha.animateTo(1f, animationSpec = tween(320)) }
            launch { textOffsetY.animateTo(0f, animationSpec = tween(340, easing = FastOutSlowInEasing)) }
        }
        launch {
            delay(240L)
            lineProgress.animateTo(1f, animationSpec = tween(820, easing = FastOutSlowInEasing))
        }

        delay(1150L)
        launch { exitScale.animateTo(1.06f, animationSpec = tween(260, easing = FastOutSlowInEasing)) }
        exitAlpha.animateTo(0f, animationSpec = tween(260, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .alpha(exitAlpha.value)
            .scale(exitScale.value)
            .background(bgColor)
            .testTag("boot_splash_overlay"),
        contentAlignment = Alignment.Center
    ) {
        // Soft ambient crimson cinema glow behind the emblem
        Box(
            modifier = Modifier
                .size(260.dp)
                .scale(0.75f + 0.35f * arcProgress.value)
                .alpha(0.32f * emblemAlpha.value)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.55f),
                            goldColor.copy(alpha = 0.14f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(132.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val outerStroke = 2.8.dp.toPx()
                    val innerStroke = 1.6.dp.toPx()
                    val outerInset = outerStroke
                    val innerInset = 11.dp.toPx()

                    drawArc(
                        brush = Brush.sweepGradient(
                            listOf(primaryColor, goldColor, primaryColor)
                        ),
                        startAngle = arcRotation.value,
                        sweepAngle = 270f * arcProgress.value,
                        useCenter = false,
                        topLeft = Offset(outerInset, outerInset),
                        size = Size(size.width - outerInset * 2, size.height - outerInset * 2),
                        style = Stroke(width = outerStroke, cap = StrokeCap.Round)
                    )

                    drawArc(
                        color = goldColor.copy(alpha = 0.58f),
                        startAngle = -arcRotation.value + 140f,
                        sweepAngle = 150f * arcProgress.value,
                        useCenter = false,
                        topLeft = Offset(innerInset, innerInset),
                        size = Size(size.width - innerInset * 2, size.height - innerInset * 2),
                        style = Stroke(width = innerStroke, cap = StrokeCap.Round)
                    )
                }

                // Curved white squircle emblem badge
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .scale(emblemScale.value)
                        .alpha(emblemAlpha.value)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White)
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_foreground_img),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .alpha(textAlpha.value)
                    .padding(top = textOffsetY.value.coerceAtLeast(0f).dp)
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    letterSpacing = 1.2.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "アニです",
                    style = MaterialTheme.typography.labelMedium,
                    color = goldColor,
                    letterSpacing = 3.sp
                )
                Spacer(Modifier.height(18.dp))
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(lineProgress.value.coerceIn(0f, 1f))
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(listOf(primaryColor, goldColor))
                            )
                    )
                }
            }
        }
    }
}
