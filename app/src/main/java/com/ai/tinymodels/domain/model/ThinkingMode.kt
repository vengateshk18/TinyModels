package com.ai.tinymodels.domain.model

/** Controls whether the model should emit reasoning/thinking before answering. */
enum class ThinkingMode {
    /** Show the model's reasoning when available. */
    THINKING,

    /** Prefer a direct answer without visible reasoning. */
    ANSWER_ONLY;

    val thinkingEnabled: Boolean get() = this == THINKING
}
