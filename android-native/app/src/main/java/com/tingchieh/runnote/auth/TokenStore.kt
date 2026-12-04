package com.tingchieh.runnote.auth

interface TokenStore {
    fun readSession(): StoredAuthSession?
    fun saveSession(session: StoredAuthSession)
    fun clearSession()
    fun readLastServerUrl(): String?
    fun saveLastServerUrl(serverUrl: String)

    /** Forgets everything, including the remembered server URL (used when switching servers). */
    fun clearAll() = clearSession()
}
