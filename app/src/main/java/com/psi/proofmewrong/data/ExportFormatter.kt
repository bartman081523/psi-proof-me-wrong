package com.psi.proofmewrong.data

import com.psi.proofmewrong.domain.PsiTrialRecord

/**
 * Formats trial records as CSV or JSON for external permutation tests (e.g. in Python).
 */
object ExportFormatter {

    fun toCsv(records: List<PsiTrialRecord>): String {
        val header = listOf(
            "id",
            "timestamp_ms",
            "event_type",
            "source_package",
            "actual_sender_id",
            "actual_sender_name",
            "predicted_contact_ids",
            "is_other_selected",
            "free_text_guess",
            "confidence",
            "status",
            "is_binary_hit",
            "weighted_score",
            "actual_prior",
            "null_hit_probability",
            "surprisal_bits",
            "brier_score",
            "frequency_baseline_hit"
        ).joinToString(",")

        val rows = records.map { r ->
            listOf(
                r.id.toString(),
                r.timestampMillis.toString(),
                r.eventType.name,
                escapeCsv(r.sourcePackage),
                escapeCsv(r.actualSenderId),
                escapeCsv(r.actualSenderName),
                escapeCsv(r.predictedContactIds.joinToString(";")),
                r.isOtherSelected.toString(),
                escapeCsv(r.freeTextGuess),
                r.confidence.name,
                r.status.name,
                r.isBinaryHit.toString(),
                r.weightedScore.toString(),
                r.actualPrior.toString(),
                r.nullHitProbability.toString(),
                r.surprisalBits.toString(),
                r.brierScore.toString(),
                r.frequencyBaselineHit.toString()
            ).joinToString(",")
        }

        return (listOf(header) + rows).joinToString("\n")
    }

    fun toJson(records: List<PsiTrialRecord>): String {
        val items = records.joinToString(",\n") { r ->
            """
            |  {
            |    "id": ${r.id},
            |    "timestampMillis": ${r.timestampMillis},
            |    "eventType": "${r.eventType.name}",
            |    "sourcePackage": "${escapeJson(r.sourcePackage)}",
            |    "actualSenderId": "${escapeJson(r.actualSenderId)}",
            |    "actualSenderName": "${escapeJson(r.actualSenderName)}",
            |    "predictedContactIds": [${r.predictedContactIds.joinToString(",") { "\"${escapeJson(it)}\"" }}],
            |    "isOtherSelected": ${r.isOtherSelected},
            |    "freeTextGuess": "${escapeJson(r.freeTextGuess)}",
            |    "confidence": "${r.confidence.name}",
            |    "status": "${r.status.name}",
            |    "isBinaryHit": ${r.isBinaryHit},
            |    "weightedScore": ${r.weightedScore},
            |    "actualPrior": ${r.actualPrior},
            |    "nullHitProbability": ${r.nullHitProbability},
            |    "surprisalBits": ${r.surprisalBits},
            |    "brierScore": ${r.brierScore},
            |    "frequencyBaselineHit": ${r.frequencyBaselineHit}
            |  }
            """.trimMargin()
        }
        return "[\n$items\n]"
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n')
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }

    private fun escapeJson(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
    }
}
