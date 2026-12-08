package com.ai.tinymodels.domain.model

data class DiscoverFollows(
    val tagsAndTopics: Set<String> = emptySet(),
    val authors: Set<String> = emptySet()
) {
    val isEmpty: Boolean get() = tagsAndTopics.isEmpty() && authors.isEmpty()

    companion object {
        fun parse(tagsAndTopics: String, authors: String): DiscoverFollows =
            DiscoverFollows(parseTerms(tagsAndTopics), parseTerms(authors))

        private fun parseTerms(input: String): Set<String> = input.split(',', '\n', '，', '、')
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(String::lowercase)
            .toSet()
    }
}
