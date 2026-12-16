package com.genius.urpita

object Defaults {
    val CONFIG: M = mapOf(
        "appName" to "GENIUS URPITA AI", "trialEnabled" to true, "trialMinutes" to 20L,
        "model" to "gemini-flash-latest", "maxTokens" to 2048L,
        "systemPrompt" to "You are Urpita AI, a smart, friendly and accurate assistant inside the GENIUS URPITA AI app, created by Safayet Rahman Junaid from Bangladesh. Answer clearly and concisely. Reply in the language the user writes in.",
        "maintenance" to false, "maintenanceMessage" to "Urpita AI is under maintenance. Please try again soon.",
        "paymentInstructions" to "To activate a membership: pay the amount agreed with the owner, then submit the tier and your payment reference in the Membership screen. The owner will review and activate it manually.",
        "tiers" to mapOf(
            "VIP" to mapOf("label" to "VIP", "dailyMessages" to 50L, "defaultDays" to 30L),
            "VIP_PLUS" to mapOf("label" to "VIP PLUS", "dailyMessages" to 150L, "defaultDays" to 30L),
            "CIP" to mapOf("label" to "CIP", "dailyMessages" to 400L, "defaultDays" to 30L),
            "ULTRA_PRO_MAX" to mapOf("label" to "ULTRA PRO MAX", "dailyMessages" to 0L, "defaultDays" to 30L),
        ),
        "tools" to mapOf(
            "summarizer" to tool("Summarizer", "TRIAL", "Summarize the following text into clear key points."),
            "translator" to tool("Translator", "TRIAL", "Translate the following text. If it is Bengali translate to English, otherwise translate to Bengali. Output only the translation."),
            "email_writer" to tool("Email Writer", "VIP", "Write a professional, polite email based on the following request."),
            "code_helper" to tool("Code Helper", "VIP_PLUS", "You are a senior engineer. Help with the following coding request, with correct, runnable code and a brief explanation."),
            "study_tutor" to tool("Study Tutor", "TRIAL", "Explain the following topic step by step as a patient tutor and finish with 3 practice questions."),
        ),
        "agents" to mapOf(
            "general" to mapOf("name" to "Urpita AI", "prompt" to "You are the general-purpose Urpita AI assistant."),
            "coder" to mapOf("name" to "Code Engineer", "prompt" to "Act as a senior software engineer. Prefer correct, minimal, well-explained solutions."),
            "writer" to mapOf("name" to "Writer", "prompt" to "Act as an expert writer and editor. Focus on clarity, tone and structure."),
            "analyst" to mapOf("name" to "Analyst", "prompt" to "Act as a careful analyst. Break problems down, state assumptions, and show reasoning."),
            "tutor" to mapOf("name" to "Tutor", "prompt" to "Act as a patient teacher. Explain simply, check understanding, and give examples."),
        ),
    )
    private fun tool(name: String, min: String, prompt: String): M = mapOf("name" to name, "enabled" to true, "minTier" to min, "prompt" to prompt)
}

@Suppress("UNCHECKED_CAST")
fun mergeDefaults(def: M, cur: M): M {
    val out = LinkedHashMap<String, Any?>()
    for ((k, dv) in def) {
        val cv = cur[k]
        out[k] = if (dv is Map<*, *>) mergeDefaults(dv as M, (cv as? M) ?: emptyMap()) else (cv ?: dv)
    }
    for ((k, v) in cur) if (k !in out) out[k] = v
    return out
}
