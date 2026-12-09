package com.vanlinux.prive

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vanlinux.prive.ui.*

class MainActivity : FragmentActivity() {
    private val model: MainModel by viewModels()
    private var cover by mutableStateOf(true)
    private var deviceSecure by mutableStateOf(false)
    private var onAuthenticated: (() -> Unit)? = null
    private val keyguard get() = getSystemService(KeyguardManager::class.java)

    private val credentials = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.external = false
        val callback = onAuthenticated
        onAuthenticated = null
        if (it.resultCode == RESULT_OK) {
            (callback ?: { if (model.session == null) model.unlock() }).invoke()
        }
    }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_SCREEN_OFF) return
            cover = true
            updateCaptures(false)
            model.lock()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        updateCaptures(false)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        setComposeContent()
    }

    private fun setComposeContent() {
        val compose = androidx.compose.ui.platform.ComposeView(this)
        compose.setContent {
            val session = model.session
            val policy by model.policy.collectAsStateWithLifecycle()
            SideEffect { updateCaptures(!cover && session != null && policy.allowCapture) }
            val shield = if (cover) Modifier.clearAndSetSemantics { } else Modifier
            Box(Modifier.fillMaxSize().then(shield)) {
              if (session == null) {
                PriveTheme(null) {
                    LockScreen(deviceSecure, model.opening, model.lockMessage,
                        unlock = { authenticate { model.unlock() } },
                        configure = { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) })
                }
            } else {
                ExternalActions(
                    model::lock,
                    reauthenticate = { action -> authenticate(action) },
                    beginning = { model.external = true },
                    ending = { model.external = false }
                ).let { external ->
                    AppRoot(session, policy, external)
                }
              }
              if (cover) {
                  Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xff211e2c)))
              }
            }
        }
        setContentView(compose)
    }

    override fun onResume() {
        super.onResume()
        model.foreground()
        deviceSecure = keyguard.isDeviceSecure
        if (!deviceSecure && model.session != null) model.lock()
        cover = false
    }

    override fun onPause() {
        updateCaptures(false)
        cover = true
        super.onPause()
    }

    override fun onStop() {
        if (!isChangingConfigurations) model.background()
        super.onStop()
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        super.onDestroy()
    }

    private fun updateCaptures(allowed: Boolean) {
        if (allowed) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun authenticate(action: () -> Unit) {
        if (!keyguard.isDeviceSecure) {
            deviceSecure = false
            model.lock()
            return
        }
        if (onAuthenticated != null) return
        onAuthenticated = action
        model.external = true

        if (Build.VERSION.SDK_INT >= 30 && !model.policy.value.credentialOnly) {
            val allowed = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        model.external = false
                        onAuthenticated = null
                        action()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        model.external = false
                        onAuthenticated = null
                    }
                })
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
                .setTitle("Desbloquear Privé").setAllowedAuthenticators(allowed).build())
            return
        }

        @Suppress("DEPRECATION")
        val intent = keyguard.createConfirmDeviceCredentialIntent("Privé", "Confirma tu credencial para continuar.")
        if (intent == null) {
            onAuthenticated = null
            model.external = false
            model.lockMessage = "Configura un método de bloqueo en Android."
        } else {
            credentials.launch(intent)
        }
    }
}
