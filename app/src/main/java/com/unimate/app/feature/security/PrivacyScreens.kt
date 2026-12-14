package com.unimate.app.feature.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unimate.app.R
import com.unimate.app.UniMateApplication
import com.unimate.app.data.local.userPreferences
import com.unimate.app.feature.transfer.ExportChoice
import com.unimate.app.ui.components.LabeledCheckbox
import com.unimate.app.ui.components.ScreenContent
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.IconTile
import com.unimate.app.ui.components.ActionRow
import com.unimate.app.ui.components.SupportingText
import com.unimate.app.ui.components.ErrorState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val hideNotificationDetails = booleanPreferencesKey("hide_notification_details")
internal val hideWidgetDetails = booleanPreferencesKey("hide_widget_details")

@Composable
fun LockScreen(lock: AppLock, unlock: () -> Unit) {
    val context = LocalContext.current
    val keyguard = context.getSystemService(KeyguardManager::class.java)
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var signal by remember { mutableStateOf<CancellationSignal?>(null) }
    DisposableEffect(Unit) { onDispose { signal?.cancel() } }
    val device = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) unlock()
    }
    ScreenContent(compact = true) {
        Panel(compact = true) {
            IconTile(R.drawable.ic_lock)
            SectionHeader(stringResource(R.string.lock_title))
            PinField(pin, { pin = it }, stringResource(R.string.lock_pin))
            ActionRow {
                Button(enabled = !busy && pin.length >= 6, onClick = {
                    busy = true
                    val input = pin.toCharArray()
                    pin = ""
                    scope.launch {
                        try {
                            if (lock.verify(input)) unlock() else error = true
                        } catch (failure: Exception) {
                            if (failure is CancellationException) throw failure
                            error = true
                        } finally { input.fill('\u0000'); busy = false }
                    }
                }) { Text(stringResource(R.string.lock_unlock)) }
                if (keyguard.isDeviceSecure) OutlinedButton(onClick = {
                    @Suppress("DEPRECATION")
                    fun deviceCredential() {
                        keyguard.createConfirmDeviceCredentialIntent(context.getString(R.string.lock_unlock), null)?.let(device::launch)
                    }
                    if (Build.VERSION.SDK_INT >= 28) {
                        val request = CancellationSignal()
                        signal?.cancel()
                        signal = request
                        val builder = BiometricPrompt.Builder(context).setTitle(context.getString(R.string.lock_unlock))
                        if (Build.VERSION.SDK_INT >= 30) {
                            builder.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                        } else {
                            builder.setNegativeButton(context.getString(R.string.lock_device_credential), context.mainExecutor) { _, _ ->
                                deviceCredential()
                            }
                        }
                        builder.build().authenticate(request, context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlock() }
                            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED ||
                                    errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) return
                                if (Build.VERSION.SDK_INT in 28..29 && errorCode in setOf(1, 11, 12)) deviceCredential()
                                else error = true
                            }
                        })
                    } else deviceCredential()
                }) { Text(stringResource(R.string.lock_device)) }
            }
            if (error) ErrorState(stringResource(R.string.lock_wrong))
        }
    }
}

@Composable
fun PrivacyScreen(app: UniMateApplication, onLockChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    val prefs by app.userPreferences.data.collectAsStateWithLifecycle(null)
    val lock = app.appLock
    var enabled by remember { mutableStateOf(lock.enabled) }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var timeout by remember { mutableIntStateOf(lock.timeout) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    ScreenContent(compact = true) {
        Panel(compact = true) {
            IconTile(R.drawable.ic_lock)
            SectionHeader(stringResource(R.string.lock_title))
            SupportingText(stringResource(R.string.lock_guidance))
            SupportingText(stringResource(R.string.security_device_fallback))
            ExportChoice(stringResource(R.string.lock_timeout), timeout, listOf(0, 1, 5, 15),
                { if (it == 0) stringResource(R.string.lock_immediately) else stringResource(R.string.reminder_minutes, it) }) { timeout = it }
            PinField(pin, { pin = it }, stringResource(R.string.lock_pin))
            PinField(confirm, { confirm = it }, stringResource(R.string.lock_repeat_pin))
            ActionRow {
                Button(enabled = !busy && pin.length >= 6 && pin == confirm, onClick = {
                    val secret = pin.toCharArray()
                    busy = true
                    scope.launch {
                        try {
                            lock.configure(secret, timeout)
                            enabled = true
                            failed = false
                            onLockChanged()
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            failed = true
                        } finally { secret.fill('\u0000'); pin = ""; confirm = ""; busy = false }
                    }
                }) { Text(stringResource(R.string.lock_enable)) }
                if (enabled) OutlinedButton(enabled = !busy, onClick = {
                    lock.disable()
                    enabled = false
                    onLockChanged()
                }) { Text(stringResource(R.string.lock_disable)) }
            }
            if (failed) ErrorState(stringResource(R.string.lock_setup_error))
        }
        Panel(compact = true) {
            LabeledCheckbox(stringResource(R.string.hide_notification_details), prefs?.get(hideNotificationDetails) == true) { value ->
                scope.launch {
                    app.userPreferences.edit { it[hideNotificationDetails] = value }
                    app.androidReminders.clearAfterRestore()
                    app.reminderEngine.refresh()
                }
            }
            LabeledCheckbox(stringResource(R.string.hide_widget_details), prefs?.get(hideWidgetDetails) == true) { value ->
                scope.launch { app.userPreferences.edit { it[hideWidgetDetails] = value } }
            }
        }
    }
}

@Composable
private fun PinField(value: String, change: (String) -> Unit, label: String) {
    OutlinedTextField(value, { change(it.filter { char -> char in '0'..'9' }.take(12)) },
        modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
}
