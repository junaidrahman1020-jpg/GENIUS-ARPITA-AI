package com.genius.urpita

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

sealed class Ui {
    object Loading : Ui()
    data class SignedOut(val error: String? = null) : Ui()
    data class Ready(val s: Sess) : Ui()
}

class AppVM : ViewModel() {
    val ui = MutableStateFlow<Ui>(Ui.Loading)
    val chat = mutableStateListOf<ChatMsg>()
    var sending by mutableStateOf(false)
    var agent by mutableStateOf("general")
    var autoSend by mutableStateOf<Pair<String?, String>?>(null)

    init {
        viewModelScope.launch {
            if (Firebase.auth.currentUser == null) ui.value = Ui.SignedOut() else bootstrap()
        }
    }

    private suspend fun bootstrap() {
        try {
            // The SERVER decides the role (owner email check). The client only displays it.
            val r = Api.call("bootstrapUser")
            Firebase.auth.currentUser?.getIdToken(true)?.await()
            ui.value = Ui.Ready(parseSess(r))
        } catch (e: Exception) {
            Firebase.auth.signOut()
            ui.value = Ui.SignedOut(errMsg(e))
        }
    }

    fun signIn(activity: Activity) {
        viewModelScope.launch {
            ui.value = Ui.Loading
            try {
                val option = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(activity.getString(R.string.default_web_client_id))
                    .build()
                val res = CredentialManager.create(activity)
                    .getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
                val g = GoogleIdTokenCredential.createFrom(res.credential.data)
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(g.idToken, null)).await()
                bootstrap()
            } catch (e: Exception) {
                ui.value = Ui.SignedOut(errMsg(e))
            }
        }
    }

    fun signOut(activity: Activity) {
        viewModelScope.launch {
            Firebase.auth.signOut()
            runCatching { CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest()) }
            chat.clear(); agent = "general"; autoSend = null
            ui.value = Ui.SignedOut()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            runCatching { Api.call("getStatus") }.onSuccess { ui.value = Ui.Ready(parseSess(it)) }
        }
    }

    fun send(text: String, tool: String? = null) {
        if (sending || text.isBlank()) return
        val history = chat.filter { it.role == "user" || it.role == "assistant" }.takeLast(10)
            .map { mapOf("role" to it.role, "content" to it.text) }
        chat.add(ChatMsg("user", text)); sending = true
        viewModelScope.launch {
            try {
                val r = Api.call("chat", mapOf("message" to text, "agent" to agent, "tool" to tool, "history" to history))
                chat.add(ChatMsg("assistant", r.s("reply")))
            } catch (e: Exception) {
                chat.add(ChatMsg("error", errMsg(e)))
            } finally {
                sending = false; refresh()
            }
        }
    }
}
