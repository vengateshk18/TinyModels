package com.ai.tinymodels.data.discover

import org.json.JSONArray
import org.json.JSONObject

/** How a paper or post is stored on the phone. */
internal object DiscoverEntryJson {
    fun encode(entry: DiscoverEntry): JSONObject = JSONObject().put("id", entry.id).put("title", entry.title).put("date", entry.date)
        .put("summary", entry.summary).put("authors", entry.authors).put("thumbnail", entry.thumbnail)
        .put("takeaway", entry.takeaway).put("takeawayModel", entry.takeawayModel)
        .put("upvotes", entry.upvotes).put("projectPage", entry.projectPage).put("githubRepo", entry.githubRepo)
        .put("tags", JSONArray(entry.tags)).put("community", entry.community).put("changelog", entry.changelog)
        .put("organization", entry.organization).put("submittedAt", entry.submittedAt)
        .put("comments", entry.comments).put("githubStars", entry.githubStars).put("hasMedia", entry.hasMedia)
        .put("readingMinutes", entry.readingMinutes)

    fun decode(entry: JSONObject): DiscoverEntry = DiscoverEntry(
        id = entry.getString("id"),
        title = entry.getString("title"),
        date = entry.getString("date"),
        summary = entry.getString("summary"),
        authors = entry.getString("authors"),
        thumbnail = entry.optString("thumbnail"),
        takeaway = entry.optString("takeaway"),
        takeawayModel = entry.optString("takeawayModel"),
        upvotes = entry.optInt("upvotes", -1).takeIf { it >= 0 },
        projectPage = DiscoverFeeds.httpsLink(entry.optString("projectPage")),
        githubRepo = DiscoverFeeds.httpsLink(entry.optString("githubRepo")),
        tags = entry.optJSONArray("tags")?.let { tags -> (0 until tags.length()).map(tags::getString) }.orEmpty(),
        community = entry.optBoolean("community"),
        changelog = entry.optBoolean("changelog"),
        organization = entry.optString("organization"),
        submittedAt = entry.optString("submittedAt"),
        comments = entry.optInt("comments", -1).takeIf { it >= 0 },
        githubStars = entry.optInt("githubStars", -1).takeIf { it >= 0 },
        hasMedia = entry.optBoolean("hasMedia"),
        readingMinutes = entry.optInt("readingMinutes", -1).takeIf { it > 0 }
    )
}
