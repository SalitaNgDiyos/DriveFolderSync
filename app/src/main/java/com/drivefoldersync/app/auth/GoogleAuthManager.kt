package com.drivefoldersync.app.auth

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class GoogleAuthManager(private val context: Context) {

    companion object {
        const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive"
    }

    private val signInClient: GoogleSignInClient by lazy {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(DRIVE_SCOPE))
            .build()
        GoogleSignIn.getClient(context, options)
    }

    fun getSignedInAccount(): GoogleSignInAccount? {
        val account = GoogleSignIn.getLastSignedInAccount(context) ?: return null
        return if (GoogleSignIn.hasPermissions(account, Scope(DRIVE_SCOPE))) account else null
    }

    fun getSignInIntent(): Intent = signInClient.signInIntent

    suspend fun signOut() {
        signInClient.signOut().await()
    }

    /**
     * Fetches a fresh OAuth 2.0 Bearer access token for Google Drive REST API v3.
     */
    suspend fun getAccessToken(): String = withContext(Dispatchers.IO) {
        val account = getSignedInAccount()?.account
            ?: throw IllegalStateException("Not signed in to Google Drive. Please sign in first.")
        GoogleAuthUtil.getToken(context, account, "oauth2:$DRIVE_SCOPE")
    }
}
