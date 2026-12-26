package com.plainbee.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class Course(val path: String, val code: String, val className: String)

@Serializable
data class Announcement(
    val path: String,
    val title: String,
    val course: String? = null,
    val className: String? = null,
    val excerpt: String,
    @Serializable(IstanbulTime::class) val date: Instant? = null,
    val author: String? = null,
)

@Serializable
data class AnnouncementDetail(
    val title: String,
    @Serializable(IstanbulTime::class) val date: Instant? = null,
    val author: String? = null,
    val body: List<List<TextRun>>,
)

@Serializable
data class Assignment(
    val path: String,
    val title: String,
    val course: String? = null,
    val className: String? = null,
    @Serializable(IstanbulTime::class) val start: Instant? = null,
    @Serializable(IstanbulTime::class) val end: Instant? = null,
    val requiredFiles: Int? = null,
    val uploadedFiles: Int? = null,
    val canSubmit: Boolean,
) {
    val isComplete: Boolean
        get() = requiredFiles != null && uploadedFiles != null && requiredFiles > 0 && uploadedFiles >= requiredFiles
}

@Serializable
data class AssignmentDetail(
    val title: String,
    @Serializable(IstanbulTime::class) val start: Instant? = null,
    @Serializable(IstanbulTime::class) val end: Instant? = null,
    val canSubmit: Boolean,
    val body: List<List<TextRun>>,
    val files: List<FileItem>,
    val requirements: List<LabeledItem>,
)

@Serializable
data class FileItem(
    val path: String,
    val name: String,
    val type: String? = null,
    val kind: Kind,
    val size: String,
    @Serializable(IstanbulTime::class) val date: Instant? = null,
) {
    @Serializable
    enum class Kind {
        @SerialName("folder") FOLDER,
        @SerialName("link") LINK,
        @SerialName("file") FILE,
    }
}

@Serializable
data class GradeBook(val items: List<Grade>, val average: LabeledItem? = null)

@Serializable
data class Grade(
    val id: String,
    val name: String,
    val value: String? = null,
    val note: String? = null,
    val stats: List<LabeledItem>,
)

@Serializable
data class LabeledItem(val label: String, val value: String)

@Serializable
data class LabeledSection(val title: String, val items: List<LabeledItem>)

@Serializable
data class CourseInfo(val name: String? = null, val sections: List<LabeledSection>)

/** A styled piece of a paragraph. Ninova's HTML never reaches the native UI, only these runs do. */
@Serializable
data class TextRun(val text: String, val bold: Boolean, val italic: Boolean, val link: String? = null)
