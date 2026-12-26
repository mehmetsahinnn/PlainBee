package com.plainbee.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/**
 * OBS spreads one screen over several services, and their addresses hold ids that change per student and term.
 * This looks the ids up and joins the answers into one JSON document, so the rest of the app sees a single page.
 */
class OBSSource(private val site: NinovaSource) : NinovaSource {
    companion object {
        const val GRADUATION = "obs-graduation"
        const val EXAMS = "obs-exams"
    }

    override suspend fun text(path: String): String = when (path) {
        GRADUATION -> graduation()
        EXAMS -> exams()
        else -> throw NinovaError.Server(404)
    }

    override suspend fun download(path: String) = site.download(path)

    @Serializable
    private data class Programs(val ogrenciProgramBilgiListesi: List<Program>) {
        @Serializable
        data class Program(val ogrenciProgramId: Int)
    }

    @Serializable
    private data class Terms(val ogrenciDonemListesi: List<Term>) {
        @Serializable
        data class Term(val donemKodu: String, val akademikDonemId: Int)
    }

    private suspend fun graduation(): String = coroutineScope {
        val enrolled = async { enrolledCourses() }
        val program = decode<Programs>(get("OgrenciProgamListesi/")).ogrenciProgramBilgiListesi.firstOrNull() ?: throw NinovaError.UnexpectedPage
        val plan = get("MezuniyetimeNeKaldi/${program.ogrenciProgramId}")
        val groups = decode<GraduationPlan>(plan).openGroups.map { id -> """{"id":$id,"courses":${get("GrupDersBilgi/$id")}}""" }
        """{"plan":$plan,"groups":[${groups.joinToString(",")}],"enrolled":${enrolled.await()}}"""
    }

    private suspend fun exams(): String {
        val term = newestTerm() ?: return """{"finalBilgiList":[]}"""
        return get("Takvim/FinalTakvimi?donemId=$term")
    }

    private suspend fun enrolledCourses(): String {
        val term = newestTerm() ?: return """{"kayitSinifResultList":[]}"""
        return get("sinif/KayitliSinifListesi/$term")
    }

    /** Codes such as "202710" sort by time. OBS's own "sonAkademikDurumDonemId" marks the last graded term instead. */
    private suspend fun newestTerm(): Int? = decode<Terms>(get("DonemListesi/")).ogrenciDonemListesi.maxByOrNull { it.donemKodu }?.akademikDonemId

    private suspend fun get(service: String) = site.text("/api/ogrenci/$service")

    private inline fun <reified T> decode(text: String): T = try {
        ninovaJson.decodeFromString(text)
    } catch (_: SerializationException) {
        throw NinovaError.UnexpectedPage
    }
}
