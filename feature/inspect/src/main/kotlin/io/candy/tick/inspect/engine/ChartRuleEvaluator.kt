package io.candy.tick.inspect.engine

import android.content.Context
import io.candy.tick.feature.inspect.R
import io.candy.tick.inspect.FeatureBadge
import io.candy.tick.inspect.FeatureKind
import io.candy.tick.inspect.rules.ChartDexClassQuery
import io.candy.tick.inspect.rules.ChartRuleCondition
import io.candy.tick.inspect.rules.ChartRuleDefinition

/**
 * Aggregated static & runtime signals for evaluating declarative LibChecker-Rules chart/feature rules.
 */
data class ChartEvalSignals(
    val targetSdk: Int,
    val nativeLibNames: Set<String>,
    val archiveEntries: Set<String>,
    val manifestSignals: ManifestSignals,
    val requestedPermissions: Set<String>,
    val hasAdaptiveIcon: Boolean,
    val matchedDexQueries: Set<ChartDexClassQuery> = emptySet(),
)

/**
 * Evaluates declarative `chart/cloud/v1` rules (`predicate` & `facets`) into [FeatureBadge] items.
 * Uses three-valued logic (`true` / `false` / `null` when DEX evidence is not yet scanned) so
 * non-DEX rules appear immediately on first paint while `not(dex_class)` never false-positives.
 */
object ChartRuleEvaluator {

    /**
     * Built-in `FeatureDetector` badges already cover these capabilities with richer local detail.
     * Skip duplicates if upstream adds matching chart rules in the future.
     */
    private val EXCLUDED_DUPLICATE_RULE_IDS = setOf(
        "official.kotlin",
        "official.jetpack-compose",
        "official.compose",
        "official.16kb-page-size",
        "official.xposed",
        "official.pwa",
        "official.play-app-signing",
    )

    private const val MAX_CONDITION_DEPTH = 32

    fun collectNeededArchiveEntries(definitions: List<ChartRuleDefinition>): Set<String> {
        val out = LinkedHashSet<String>()
        for (def in definitions) {
            if (def.releaseChannel != "stable") continue
            if (def.id in EXCLUDED_DUPLICATE_RULE_IDS) continue
            forEachCondition(def) { cond ->
                if (cond.evidence == "archive_entry") {
                    out += cond.value?.strings.orEmpty()
                }
            }
        }
        return out
    }

    fun collectDexQueries(definitions: List<ChartRuleDefinition>): Set<ChartDexClassQuery> {
        val out = LinkedHashSet<ChartDexClassQuery>()
        for (def in definitions) {
            if (def.releaseChannel != "stable") continue
            if (def.id in EXCLUDED_DUPLICATE_RULE_IDS) continue
            forEachCondition(def) { cond ->
                if (cond.evidence == "dex_class") {
                    out += cond.value?.dexClasses.orEmpty()
                }
            }
        }
        return out
    }

    fun evaluate(
        context: Context,
        definitions: List<ChartRuleDefinition>,
        signals: ChartEvalSignals,
        dexReady: Boolean,
        language: String,
    ): List<FeatureBadge> = evaluateCore(
        definitions = definitions,
        signals = signals,
        dexReady = dexReady,
        language = language,
        categoryLabel = context.getString(R.string.inspect_feature_cloud_category),
        resultLabel = context.getString(R.string.inspect_feature_cloud_result),
        ruleIdLabel = context.getString(R.string.inspect_feature_cloud_rule_id),
    )

    internal fun evaluateCore(
        definitions: List<ChartRuleDefinition>,
        signals: ChartEvalSignals,
        dexReady: Boolean,
        language: String,
        categoryLabel: String = "Category",
        resultLabel: String = "Result",
        ruleIdLabel: String = "Rule ID",
    ): List<FeatureBadge> {
        if (definitions.isEmpty()) return emptyList()
        val badges = mutableListOf<FeatureBadge>()
        for (def in definitions) {
            if (def.releaseChannel != "stable") continue
            if (def.id in EXCLUDED_DUPLICATE_RULE_IDS) continue
            val defTitle = def.title.resolve(language).ifBlank { def.id }
            val defDesc = def.details.description.resolve(language)
            val refUrl = def.details.referenceUrl.takeIf { it.startsWith("https://") }

            when (def.calculation.kind) {
                "predicate" -> {
                    val pred = def.calculation.predicate ?: continue
                    val cond = pred.effectiveCondition() ?: continue
                    if (evalCondition(cond, signals, dexReady) == true) {
                        val matchedTitle = pred.matchedTitle.resolve(language).ifBlank { defTitle }
                        badges += FeatureBadge(
                            kind = FeatureKind.CLOUD_RULE,
                            title = defTitle,
                            summary = defDesc.ifBlank { matchedTitle },
                            detailLines = listOf(
                                resultLabel to matchedTitle,
                                ruleIdLabel to def.id,
                            ),
                            sourceUrl = refUrl,
                            chipLabel = defTitle,
                            cloudRuleId = def.id,
                        )
                    }
                }

                "facets" -> {
                    val facets = def.calculation.facets ?: continue
                    for (item in facets.items) {
                        if (evalCondition(item.condition, signals, dexReady) == true) {
                            val fullTitle = item.title.resolve(language).ifBlank { item.id }
                            val shortLabel = item.shortTitle?.resolve(language)?.takeIf { it.isNotBlank() } ?: fullTitle
                            val ruleId = "${def.id}:${item.id}"
                            badges += FeatureBadge(
                                kind = FeatureKind.CLOUD_RULE,
                                title = fullTitle,
                                summary = defDesc.ifBlank { defTitle },
                                detailLines = listOf(
                                    categoryLabel to defTitle,
                                    resultLabel to fullTitle,
                                    ruleIdLabel to ruleId,
                                ),
                                sourceUrl = refUrl,
                                chipLabel = shortLabel,
                                cloudRuleId = ruleId,
                            )
                        }
                    }
                }
            }
        }
        return badges
    }

    internal fun evalCondition(
        condition: ChartRuleCondition,
        signals: ChartEvalSignals,
        dexReady: Boolean,
        depth: Int = 0,
    ): Boolean? {
        if (depth >= MAX_CONDITION_DEPTH) return false
        if (condition.all.isNotEmpty()) {
            var hasUnknown = false
            for (child in condition.all) {
                when (evalCondition(child, signals, dexReady, depth + 1)) {
                    false -> return false
                    null -> hasUnknown = true
                    true -> Unit
                }
            }
            return if (hasUnknown) null else true
        }
        if (condition.any.isNotEmpty()) {
            var hasUnknown = false
            for (child in condition.any) {
                when (evalCondition(child, signals, dexReady, depth + 1)) {
                    true -> return true
                    null -> hasUnknown = true
                    false -> Unit
                }
            }
            return if (hasUnknown) null else false
        }
        condition.not?.let { inner ->
            return evalCondition(inner, signals, dexReady, depth + 1)?.let { !it }
        }

        val evidence = condition.evidence ?: return false
        val op = condition.operator ?: return false
        val value = condition.value ?: return false

        return when (evidence) {
            "target_sdk" -> {
                val target = value.integer ?: return false
                when (op) {
                    "equal" -> signals.targetSdk == target
                    "greater_than_or_equal" -> signals.targetSdk >= target
                    "less_than_or_equal" -> signals.targetSdk <= target
                    else -> false
                }
            }

            "native_library" -> {
                val lib = value.string ?: return false
                op == "contains" && lib in signals.nativeLibNames
            }

            "dex_class" -> {
                if (op != "contains_any") return false
                if (!dexReady) return null
                value.dexClasses.any { it in signals.matchedDexQueries }
            }

            "archive_entry" -> {
                op == "contains_any" && value.strings.any { it in signals.archiveEntries }
            }

            "manifest_receiver_action" -> {
                op == "contains_any" && value.strings.any { it in signals.manifestSignals.receiverActions }
            }

            "manifest_attribute" -> {
                val attr = value.manifestAttribute ?: return false
                if (op != "equal" || attr.element != "application") return false
                signals.manifestSignals.applicationBoolAttrs[attr.name] == attr.boolean
            }

            "requested_permission" -> {
                op == "contains_any" && value.strings.any { it in signals.requestedPermissions }
            }

            "application_icon_trait" -> {
                if (op != "contains_any") return false
                value.strings.any { trait ->
                    when (trait) {
                        "adaptive" -> signals.hasAdaptiveIcon
                        else -> false
                    }
                }
            }

            else -> false
        }
    }

    private fun forEachCondition(def: ChartRuleDefinition, visitor: (ChartRuleCondition) -> Unit) {
        fun walk(c: ChartRuleCondition, depth: Int) {
            if (depth >= MAX_CONDITION_DEPTH) return
            visitor(c)
            c.all.forEach { walk(it, depth + 1) }
            c.any.forEach { walk(it, depth + 1) }
            c.not?.let { walk(it, depth + 1) }
        }
        when (def.calculation.kind) {
            "predicate" -> def.calculation.predicate?.effectiveCondition()?.let { walk(it, 0) }
            "facets" -> def.calculation.facets?.items?.forEach { walk(it.condition, 0) }
        }
    }
}
