package com.vyawn.sdk

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SquadUiState(
    val currentUserName: String? = null,
    val nameInput: String = "",
    val isSigningIn: Boolean = false,
    val dailyQuote: QuoteDto? = null,
    val pings: List<PingPost> = emptyList(),
    val draftMessage: String = "",
    val notificationsEnabled: Boolean = true,
    val statusBanner: String? = null
)

class SquadViewModel : ViewModel() {

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    private val _uiState = MutableStateFlow(
        SquadUiState(
            currentUserName = auth.currentUser?.displayName,
            nameInput = auth.currentUser?.displayName ?: ""
        )
    )
    val uiState: StateFlow<SquadUiState> = _uiState.asStateFlow()

    init {
        subscribeToPushTopic(true)
        listenToLivePings()
        fetchRandomQuote()
    }

    // Firestore automatically serves cached local disk data when offline
    // and seamlessly merges live server updates when back online
    private fun listenToLivePings() {
        db.collection("pings")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("SquadFirestore", "Listen error", error)
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    val liveList = snapshot.documents.mapNotNull { doc ->
                        val sender = doc.getString("sender") ?: return@mapNotNull null
                        val message = doc.getString("message") ?: return@mapNotNull null
                        val createdAt = doc.getLong("createdAt") ?: 0L
                        PingPost(
                            id = doc.id,
                            sender = sender,
                            message = message,
                            timestamp = formatTime(createdAt)
                        )
                    }
                    _uiState.update { it.copy(pings = liveList) }
                }
            }
    }

    fun onNameInputChanged(name: String) {
        _uiState.update { it.copy(nameInput = name) }
    }

    fun completeOnboarding() {
        val chosenName = _uiState.value.nameInput.trim()
        if (chosenName.isBlank()) return

        _uiState.update { it.copy(isSigningIn = true) }

        val user = auth.currentUser
        if (user != null) {
            updateDisplayName(chosenName)
        } else {
            auth.signInAnonymously()
                .addOnSuccessListener { updateDisplayName(chosenName) }
                .addOnFailureListener {
                    _uiState.update { it.copy(isSigningIn = false) }
                }
        }
    }

    private fun updateDisplayName(chosenName: String) {
        val profileUpdates = userProfileChangeRequest { displayName = chosenName }
        auth.currentUser?.updateProfile(profileUpdates)?.addOnCompleteListener {
            _uiState.update {
                it.copy(
                    currentUserName = chosenName,
                    isSigningIn = false,
                    statusBanner = "Nickname updated to $chosenName"
                )
            }
        }
    }

    fun toggleTopicSubscription(enabled: Boolean) {
        _uiState.update { it.copy(notificationsEnabled = enabled) }
        subscribeToPushTopic(enabled)
    }

    private fun subscribeToPushTopic(enabled: Boolean) {
        val messaging = FirebaseMessaging.getInstance()
        if (enabled) {
            messaging.subscribeToTopic("squad_alerts")
        } else {
            messaging.unsubscribeFromTopic("squad_alerts")
        }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun fetchRandomQuote() {
        viewModelScope.launch {
            try {
                val quote = NetworkModule.quoteApi.getRandomQuote()
                _uiState.update { it.copy(dailyQuote = quote) }
            } catch (e: Exception) {
                Log.e("SquadNetwork", "Offline - keeping previous quote", e)
            }
        }
    }

    fun onDraftChanged(newText: String) {
        _uiState.update { it.copy(draftMessage = newText) }
    }

    fun sendPing() {
        val text = _uiState.value.draftMessage.trim()
        val sender = _uiState.value.currentUserName ?: return
        if (text.isBlank()) return

        _uiState.update { it.copy(draftMessage = "") }

        val pingData = hashMapOf(
            "uid" to (auth.currentUser?.uid ?: ""),
            "sender" to sender,
            "message" to text,
            "createdAt" to System.currentTimeMillis()
        )

        db.collection("pings").add(pingData)
    }

    private fun formatTime(millis: Long): String {
        if (millis == 0L) return "Now"
        val formatter = SimpleDateFormat("hh:mm a", Locale.getDefault())
        return formatter.format(Date(millis))
    }
}