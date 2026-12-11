package com.example

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.auth.mapAuthErrorMessage
import com.example.auth.mapFirebaseAuthErrorCode
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import org.junit.Assert.assertTrue
import org.junit.Test

class MiraAuthUnitTest {

    @Test
    fun `mapFirebaseAuthErrorCode explains disabled Google provider cleanly`() {
        val message = mapFirebaseAuthErrorCode("ERROR_OPERATION_NOT_ALLOWED", "Provider disabled")
        assertTrue(message.contains("Google Sign-In provider is disabled", ignoreCase = true))
    }

    @Test
    fun `mapFirebaseAuthErrorCode explains invalid credential token mismatch`() {
        val message = mapFirebaseAuthErrorCode("ERROR_INVALID_CREDENTIAL", "Invalid id token")
        assertTrue(message.contains("default_web_client_id", ignoreCase = true))
        assertTrue(message.contains("SHA-1/SHA-256", ignoreCase = true))
    }

    @Test
    fun `mapFirebaseAuthErrorCode handles network and rate limit errors`() {
        val networkMsg = mapFirebaseAuthErrorCode("ERROR_NETWORK_REQUEST_FAILED", "No network")
        assertTrue(networkMsg.contains("Network error", ignoreCase = true))

        val disabledMsg = mapFirebaseAuthErrorCode("ERROR_USER_DISABLED", null)
        assertTrue(disabledMsg.contains("disabled", ignoreCase = true))

        val throttleMsg = mapFirebaseAuthErrorCode("ERROR_TOO_MANY_REQUESTS", null)
        assertTrue(throttleMsg.contains("Too many sign-in attempts", ignoreCase = true))
    }

    @Test
    fun `mapAuthErrorMessage explains Credential Manager cancellation and config errors`() {
        val cancelMsg = mapAuthErrorMessage(GetCredentialCancellationException("User cancelled"))
        assertTrue(cancelMsg.contains("SHA-1/SHA-256", ignoreCase = true))

        val configMsg = mapAuthErrorMessage(GetCredentialProviderConfigurationException("Bad config"))
        assertTrue(configMsg.contains("misconfigured", ignoreCase = true))

        val noCredMsg = mapAuthErrorMessage(NoCredentialException("No credential"))
        assertTrue(noCredMsg.contains("No Google account credential", ignoreCase = true))

        val interruptedMsg = mapAuthErrorMessage(GetCredentialInterruptedException("Interrupted"))
        assertTrue(interruptedMsg.contains("interrupted", ignoreCase = true))

        val unsupportedMsg = mapAuthErrorMessage(GetCredentialUnsupportedException("Unsupported"))
        assertTrue(unsupportedMsg.contains("unavailable", ignoreCase = true))

        val tokenParseMsg = mapAuthErrorMessage(GoogleIdTokenParsingException(IllegalArgumentException("Bad bundle")))
        assertTrue(tokenParseMsg.contains("Google ID token", ignoreCase = true))
    }
}
