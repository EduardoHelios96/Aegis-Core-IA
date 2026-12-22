package com.example.data.model

/**
 * Active query/learning motor selected by the user from the top HUD selector.
 * Persisted via PreferencesManager so the choice survives app restarts.
 */
enum class QueryEngineMode(
    val label: String,
    val badgeLabel: String,
    val headerSubtitle: String,
    val isPublicWeb: Boolean
) {
    AUTO(
        label = "Auto",
        badgeLabel = "AUTO · HÍBRIDO",
        headerSubtitle = "HUD · Auto (Gemini + Web)",
        isPublicWeb = false
    ),
    GEMINI(
        label = "Gemini",
        badgeLabel = "ONLINE · GEMINI",
        headerSubtitle = "HUD · Modo Gemini",
        isPublicWeb = false
    ),
    WIKIPEDIA(
        label = "Wikipedia",
        badgeLabel = "WEB · WIKIPEDIA",
        headerSubtitle = "HUD · Modo Wikipedia",
        isPublicWeb = true
    ),
    DUCKDUCKGO(
        label = "DuckDuckGo",
        badgeLabel = "WEB · DUCKDUCKGO",
        headerSubtitle = "HUD · Modo DuckDuckGo",
        isPublicWeb = true
    ),
    ARXIV(
        label = "arXiv",
        badgeLabel = "WEB · ARXIV",
        headerSubtitle = "HUD · Modo arXiv",
        isPublicWeb = true
    ),
    OFFLINE(
        label = "Offline",
        badgeLabel = "OFFLINE LOCAL",
        headerSubtitle = "HUD · Modo Offline",
        isPublicWeb = false
    );

    /** Returns true when this motor allows outbound HTTP/cloud requests. */
    fun allowsOutboundNetwork(): Boolean = this != OFFLINE

    companion object {
        fun fromString(raw: String): QueryEngineMode {
            return entries.firstOrNull {
                it.name.equals(raw, ignoreCase = true) ||
                    it.label.equals(raw, ignoreCase = true)
            } ?: AUTO
        }
    }
}
