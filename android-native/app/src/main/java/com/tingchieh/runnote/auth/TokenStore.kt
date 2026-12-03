package com.tingchieh.runnote.auth

interface TokenStore {
    fun readSession(): StoredAuthSession?
    fun saveSession(session: StoredAuthSession)
    fun clearSession()
    fun readLastServerUrl(): String?
    fun saveLastServerUrl(serverUrl: String)
}
