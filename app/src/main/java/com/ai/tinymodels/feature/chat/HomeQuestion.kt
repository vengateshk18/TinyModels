package com.ai.tinymodels.feature.chat

/**
 * Whether the question typed on Home may be sent by itself now. It waits for the model, and it stays a
 * normal draft as soon as somebody changes it.
 */
internal fun sendsHomeQuestion(question: String?, draft: String, canSend: Boolean, modelReady: Boolean): Boolean =
    !question.isNullOrBlank() && draft == question && canSend && modelReady
