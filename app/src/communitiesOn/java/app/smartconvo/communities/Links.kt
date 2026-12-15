package app.smartconvo.communities

/** Attached only to the publication currently open. Never maps a private library document. */
internal data class Link(val publicationId: String, val sha256: String, val title: String, val communityName: String)
