package com.unimate.app.feature.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.ui.components.ErrorState
import com.unimate.app.ui.components.IconTile
import com.unimate.app.ui.components.PrimaryButton

@Composable
fun OnboardingScreen(saveFailed: Boolean, onStart: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primaryContainer
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val top = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width * .85f, 0f)
                cubicTo(size.width * .58f, size.height * .16f, size.width * .21f, size.height * .07f, 0f, size.height * .24f)
                close()
            }
            val bottom = Path().apply {
                moveTo(size.width, size.height)
                lineTo(size.width * .28f, size.height)
                cubicTo(size.width * .56f, size.height * .87f, size.width * .92f, size.height * .92f, size.width, size.height * .76f)
                close()
            }
            drawPath(top, Brush.verticalGradient(listOf(accent, accent.copy(alpha = .25f)), endY = size.height * .24f))
            drawPath(bottom, accent.copy(alpha = .55f))
        }
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(painterResource(R.drawable.ic_unimate_brand), null, Modifier.size(90.dp))
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 12.dp)) {
                listOf(
                    R.drawable.ic_calendar to R.string.onboarding_timetable,
                    R.drawable.ic_bell to R.string.onboarding_reminders,
                    R.drawable.ic_records to R.string.onboarding_attendance,
                    R.drawable.ic_reports to R.string.onboarding_reports,
                ).forEach { (icon, label) ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconTile(icon)
                        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (saveFailed) ErrorState(stringResource(R.string.onboarding_save_failed))
            PrimaryButton(stringResource(R.string.action_get_started), onStart, Modifier.fillMaxWidth())
        }
    }
}
