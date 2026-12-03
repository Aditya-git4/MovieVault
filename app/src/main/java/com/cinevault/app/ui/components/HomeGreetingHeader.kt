package com.cinevault.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinevault.app.ui.theme.TextPrimary
import com.cinevault.app.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

enum class DayPhase(
    val badgeTitle: String,
    val accentColor: Color,
    val icon: ImageVector,
    val prompts: List<String>,
    val defaultRecommendationQuery: String,
    val recommendationSubtitle: String
) {
    DAWN(
        badgeTitle = "Golden Dawn",
        accentColor = Color(0xFFFBBF24),
        icon = Icons.Default.WbTwilight,
        prompts = listOf(
            "Early light, quiet mood — what's on your mind?",
            "First light cinema. Ready for a fresh story?",
            "Start the day slow with something unforgettable.",
            "Golden dawn vibes — pick your opening scene."
        ),
        defaultRecommendationQuery = "Adventure",
        recommendationSubtitle = "Bright stories for an early start"
    ),
    MORNING(
        badgeTitle = "Crisp Morning",
        accentColor = Color(0xFF38BDF8),
        icon = Icons.Default.WbSunny,
        prompts = listOf(
            "Good morning — what's on your mind today?",
            "Fresh coffee, fresh frame. What are we watching?",
            "Set the tone for today with a great pick.",
            "A bright morning deserves a brilliant story."
        ),
        defaultRecommendationQuery = "Marvel",
        recommendationSubtitle = "Energizing picks for your morning"
    ),
    NOON(
        badgeTitle = "High Noon",
        accentColor = Color(0xFFFCD34D),
        icon = Icons.Default.LightMode,
        prompts = listOf(
            "Midday break — what's on your mind right now?",
            "High noon escape. Pick a world to dive into.",
            "Pause the rush — your private screen is ready.",
            "Lunchtime cinema? Something sharp is waiting."
        ),
        defaultRecommendationQuery = "Action",
        recommendationSubtitle = "Crisp midday crowd-pleasers"
    ),
    AFTERNOON(
        badgeTitle = "Warm Afternoon",
        accentColor = Color(0xFF60A5FA),
        icon = Icons.Default.WbSunny,
        prompts = listOf(
            "Slow afternoon — what's on your mind?",
            "Drift into a story that steals the afternoon.",
            "Ready for an adventure before sunset?",
            "Curated worlds waiting for your afternoon vibe."
        ),
        defaultRecommendationQuery = "Sci-Fi",
        recommendationSubtitle = "Immersive afternoon escapes"
    ),
    DUSK(
        badgeTitle = "Velvet Dusk",
        accentColor = Color(0xFFFB7185),
        icon = Icons.Default.WbTwilight,
        prompts = listOf(
            "It's dusk — what's on your mind tonight?",
            "Golden hour fades, cinema begins. What's playing?",
            "Twilight settles in — pick a story to unwind.",
            "Velvet dusk mood. Ready to get lost in a film?"
        ),
        defaultRecommendationQuery = "Christopher Nolan",
        recommendationSubtitle = "Atmospheric twilight cinema"
    ),
    EVENING(
        badgeTitle = "Cinema Evening",
        accentColor = Color(0xFF818CF8),
        icon = Icons.Default.NightsStay,
        prompts = listOf(
            "Lights dimmed — what's on your mind this evening?",
            "Prime time in your private vault. What's next?",
            "Settle in — tonight's feature is one tap away.",
            "Popcorn ready? Let's find tonight's obsession."
        ),
        defaultRecommendationQuery = "2025",
        recommendationSubtitle = "Prime-time features for tonight"
    ),
    MIDNIGHT(
        badgeTitle = "After Hours",
        accentColor = Color(0xFF38BDF8),
        icon = Icons.Default.DarkMode,
        prompts = listOf(
            "Late night mode — what's on your mind?",
            "Still awake? Midnight stories hit different.",
            "After hours cinema. One more episode?",
            "Quiet world, glowing screen — choose your escape."
        ),
        defaultRecommendationQuery = "Thriller",
        recommendationSubtitle = "Gripping late-night picks"
    );

    companion object {
        fun current(calendar: Calendar = Calendar.getInstance()): DayPhase {
            return when (calendar.get(Calendar.HOUR_OF_DAY)) {
                in 5..7 -> DAWN
                in 8..11 -> MORNING
                in 12..13 -> NOON
                in 14..16 -> AFTERNOON
                in 17..19 -> DUSK
                in 20..22 -> EVENING
                else -> MIDNIGHT
            }
        }
    }
}

@Composable
fun HomeGreetingHeader(
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val calendar = remember { Calendar.getInstance() }
    val phase = remember(calendar) { DayPhase.current(calendar) }
    val formattedDate = remember(calendar) {
        SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(calendar.time)
    }

    var promptIndex by remember(phase) {
        mutableIntStateOf(Random.nextInt(phase.prompts.size))
    }
    val currentPrompt = phase.prompts[promptIndex % phase.prompts.size]

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Brand Row: MovieVault logo + title + compact glass search button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MovieVaultLogoMark(size = 42.dp)
                Column {
                    Text(
                        text = "MovieVault",
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 27.sp,
                            letterSpacing = (-0.7).sp
                        ),
                        color = TextPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = phase.icon,
                            contentDescription = null,
                            tint = phase.accentColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${phase.badgeTitle}  •  $formattedDate",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }
            }

            GlassIconButton(
                onClick = onSearchClick,
                icon = Icons.Default.Search,
                contentDescription = "Search movies and series",
                size = 44.dp,
                darkTint = false
            )
        }

        // Interactive Atmospheric Greeting Card (tap to shuffle random modern prompt)
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .springClickable(pressedScale = 0.98f) {
                    promptIndex = (promptIndex + 1) % phase.prompts.size
                },
            shape = RoundedCornerShape(22.dp),
            elevated = true
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                phase.accentColor.copy(alpha = 0.16f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AnimatedContent(
                            targetState = currentPrompt,
                            transitionSpec = {
                                (fadeIn() + slideInVertically { it / 3 }) togetherWith
                                    (fadeOut() + slideOutVertically { -it / 3 })
                            },
                            label = "greetingPrompt"
                        ) { prompt ->
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = FontFamily.Serif,
                                    fontStyle = FontStyle.Italic,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 18.sp,
                                    lineHeight = 24.sp
                                ),
                                color = TextPrimary
                            )
                        }

                        Text(
                            text = "Tap for a fresh vibe  •  Personalized for ${phase.badgeTitle.lowercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(phase.accentColor.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "New greeting",
                            tint = phase.accentColor,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}
