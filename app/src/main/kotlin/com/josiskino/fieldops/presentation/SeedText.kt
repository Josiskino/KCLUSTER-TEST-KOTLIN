package com.josiskino.fieldops.presentation

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.josiskino.fieldops.R
import com.josiskino.fieldops.domain.ChecklistItem
import com.josiskino.fieldops.domain.Intervention

/**
 * The demo seed stores English source text in Room. Known seed strings are shown in the
 * selected app language; any other text, such as server data, is shown unchanged.
 */
internal object SeedText {
    private val resources = mapOf(
        "Inverter maintenance" to R.string.seed_job_inverter,
        "Network outage inspection" to R.string.seed_job_outage,
        "Router replacement" to R.string.seed_job_router,
        "Agency network audit" to R.string.seed_job_audit,
        "City clinic" to R.string.seed_client_clinic,
        "District hospital" to R.string.seed_client_hospital,
        "Service desk" to R.string.seed_client_desk,
        "Regional office" to R.string.seed_client_office,
        "Inspect the site, verify service, and record the outcome." to R.string.seed_description,
        "Confirm site access" to R.string.seed_check_access,
        "Verify equipment" to R.string.seed_check_equipment,
        "Record test result" to R.string.seed_check_result,
    )

    fun localize(context: Context, text: String): String = resources[text]?.let(context::getString) ?: text
}

@Composable
internal fun seedText(text: String): String = SeedText.localize(LocalContext.current, text)

internal val Intervention.displayTitle: String @Composable get() = seedText(title)
internal val Intervention.displayClient: String @Composable get() = seedText(client)
internal val Intervention.displayDescription: String @Composable get() = seedText(description)
internal val ChecklistItem.displayLabel: String @Composable get() = seedText(label)
