package io.candy.tick.inspect.engine

import io.candy.tick.inspect.FeatureKind
import io.candy.tick.inspect.rules.ChartDexClassQuery
import io.candy.tick.inspect.rules.ChartDexNameMatcher
import io.candy.tick.inspect.rules.ChartMethodReference
import io.candy.tick.inspect.rules.ChartRuleCondition
import io.candy.tick.inspect.rules.ChartRuleValue
import io.candy.tick.inspect.rules.ChartRulesStore
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartRuleEvaluatorTest {

    private val sampleCatalogJson = """
        {
          "schemaVersion": 1,
          "definitions": [
            {
              "id": "official.itgsa",
              "revision": 4,
              "source": "official",
              "title": { "translations": { "en": "ITGSA Capabilities", "zh-Hans": "金标联盟开放能力" } },
              "details": {
                "description": { "translations": { "en": "ITGSA description", "zh-Hans": "金标联盟说明" } },
                "referenceUrl": "https://www.itgsa.com/"
              },
              "calculation": {
                "kind": "facets",
                "facets": {
                  "matchedTitle": { "translations": { "en": "ITGSA apps", "zh-Hans": "金标联盟开放能力" } },
                  "unmatchedTitle": { "translations": { "en": "Other apps", "zh-Hans": "其他应用" } },
                  "items": [
                    {
                      "id": "voip-service-kit",
                      "title": { "translations": { "en": "VoIP Service Kit", "zh-Hans": "VoIP Service Kit" } },
                      "shortTitle": { "translations": { "en": "VoIP", "zh-Hans": "VoIP" } },
                      "condition": {
                        "evidence": "dex_class",
                        "operator": "contains_any",
                        "value": {
                          "dexClasses": [
                            { "name": { "operator": "starts_with", "value": "Lcom/voip/service/" } }
                          ]
                        }
                      }
                    },
                    {
                      "id": "fair-runtime-memory",
                      "title": { "translations": { "en": "Fair Runtime Memory", "zh-Hans": "公平运行内存机制" } },
                      "shortTitle": { "translations": { "en": "Fair Memory", "zh-Hans": "公平运存机制" } },
                      "condition": {
                        "any": [
                          {
                            "evidence": "dex_class",
                            "operator": "contains_any",
                            "value": {
                              "dexClasses": [
                                {
                                  "stringConstants": ["itgsa.intent.action.TRIM", "itgsa.intent.action.KILL"],
                                  "methodReferences": [
                                    {
                                      "definingClass": "Landroid/content/IntentFilter;",
                                      "name": "<init>",
                                      "parameterTypes": ["Ljava/lang/String;"]
                                    },
                                    {
                                      "definingClass": "Landroid/content/IntentFilter;",
                                      "name": "addAction"
                                    }
                                  ]
                                }
                              ]
                            }
                          },
                          {
                            "evidence": "manifest_receiver_action",
                            "operator": "contains_any",
                            "value": { "strings": ["itgsa.intent.action.TRIM", "itgsa.intent.action.KILL"] }
                          }
                        ]
                      }
                    }
                  ]
                }
              }
            },
            {
              "id": "official.flutter",
              "revision": 2,
              "source": "official",
              "title": { "translations": { "en": "Flutter", "zh-Hans": "Flutter" } },
              "details": {
                "description": { "translations": { "en": "Flutter desc", "zh-Hans": "Flutter 说明" } },
                "referenceUrl": "https://flutter.dev/"
              },
              "calculation": {
                "kind": "predicate",
                "predicate": {
                  "evidence": "native_library",
                  "operator": "contains",
                  "value": { "string": "libflutter.so" },
                  "matchedTitle": { "translations": { "en": "Flutter apps", "zh-Hans": "Flutter 应用" } },
                  "unmatchedTitle": { "translations": { "en": "Other apps", "zh-Hans": "其他应用" } }
                }
              }
            },
            {
              "id": "official.predictive-back-gesture",
              "revision": 3,
              "source": "official",
              "title": { "translations": { "en": "Predictive back gesture", "zh-Hans": "预测性返回手势" } },
              "details": {
                "description": { "translations": { "en": "Back desc", "zh-Hans": "预测性返回说明" } },
                "referenceUrl": "https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture"
              },
              "calculation": {
                "kind": "predicate",
                "predicate": {
                  "evidence": "manifest_attribute",
                  "operator": "equal",
                  "value": {
                    "manifestAttribute": {
                      "element": "application",
                      "name": "android:enableOnBackInvokedCallback",
                      "boolean": true
                    }
                  },
                  "matchedTitle": { "translations": { "en": "Explicitly enabled", "zh-Hans": "已显式启用" } },
                  "unmatchedTitle": { "translations": { "en": "Not explicitly enabled", "zh-Hans": "未显式启用" } }
                }
              }
            },
            {
              "id": "official.kotlin",
              "revision": 1,
              "source": "official",
              "title": { "translations": { "en": "Kotlin", "zh-Hans": "Kotlin" } },
              "details": {
                "description": { "translations": { "en": "Dup", "zh-Hans": "重复" } },
                "referenceUrl": "https://kotlinlang.org/"
              },
              "calculation": {
                "kind": "predicate",
                "predicate": {
                  "evidence": "target_sdk",
                  "operator": "greater_than_or_equal",
                  "value": { "integer": 1 },
                  "matchedTitle": { "translations": { "en": "Yes", "zh-Hans": "是" } },
                  "unmatchedTitle": { "translations": { "en": "No", "zh-Hans": "否" } }
                }
              }
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `evaluates ITGSA facets, Flutter, predictive back, and skips duplicate built-in rules`() {
        val catalog = ChartRulesStore.parseCatalogJson(sampleCatalogJson)
        val dexQueries = ChartRuleEvaluator.collectDexQueries(catalog.definitions)
        assertEquals(2, dexQueries.size)

        // Phase 1: dexReady = false -> manifest_receiver_action still matches fair-runtime-memory immediately
        val initialSignals = ChartEvalSignals(
            targetSdk = 35,
            nativeLibNames = setOf("libflutter.so"),
            archiveEntries = emptySet(),
            manifestSignals = ManifestSignals(
                receiverActions = setOf("itgsa.intent.action.TRIM"),
                applicationBoolAttrs = mapOf("android:enableOnBackInvokedCallback" to true),
            ),
            requestedPermissions = emptySet(),
            hasAdaptiveIcon = false,
        )
        val initialBadges = ChartRuleEvaluator.evaluateCore(
            definitions = catalog.definitions,
            signals = initialSignals,
            dexReady = false,
            language = "zh",
        )
        assertEquals(listOf("公平运存机制", "Flutter", "预测性返回手势"), initialBadges.map { it.chipLabel })
        assertTrue(initialBadges.all { it.kind == FeatureKind.CLOUD_RULE })
        assertEquals("公平运行内存机制", initialBadges[0].title)

        // Phase 2: dexReady = true with VoIP query matched -> VoIP also appears
        val voipQuery = dexQueries.first { it.name?.value == "Lcom/voip/service/" }
        val fullBadgesEn = ChartRuleEvaluator.evaluateCore(
            definitions = catalog.definitions,
            signals = initialSignals.copy(matchedDexQueries = setOf(voipQuery)),
            dexReady = true,
            language = "en",
        )
        assertEquals(listOf("VoIP", "Fair Memory", "Flutter", "Predictive back gesture"), fullBadgesEn.map { it.chipLabel })
    }

    @Test
    fun `three-valued logic prevents false positives for negated dex_class before DEX scan finishes`() {
        val cond = ChartRuleCondition(
            not = ChartRuleCondition(
                evidence = "dex_class",
                operator = "contains_any",
                value = ChartRuleValue(
                    dexClasses = listOf(ChartDexClassQuery(name = ChartDexNameMatcher("starts_with", "Lcom/foo/"))),
                ),
            ),
        )
        val signals = ChartEvalSignals(34, emptySet(), emptySet(), ManifestSignals(), emptySet(), false)
        assertNull(ChartRuleEvaluator.evalCondition(cond, signals, dexReady = false))
        assertEquals(true, ChartRuleEvaluator.evalCondition(cond, signals, dexReady = true))
    }

    @Test
    fun `parses binary AXML for receiver intent-filter actions and application boolean attributes`() {
        val axml = buildSyntheticAxml(
            receiverAction = "itgsa.intent.action.TRIM",
            enableOnBack = true,
        )
        val signals = AxmlManifestReader.parse(axml)
        assertTrue("itgsa.intent.action.TRIM" in signals.receiverActions)
        assertEquals(true, signals.applicationBoolAttrs["android:enableOnBackInvokedCallback"])
    }

    @Test
    fun `parses obfuscated AXML receiver action via resource map fallback`() {
        val axml = buildSyntheticAxml(
            receiverAction = "itgsa.intent.action.KILL",
            enableOnBack = false,
            obfuscateNameAttr = true,
        )
        val signals = AxmlManifestReader.parse(axml)
        assertTrue("itgsa.intent.action.KILL" in signals.receiverActions)
        assertEquals(false, signals.applicationBoolAttrs["android:enableOnBackInvokedCallback"])
    }

    @Test
    fun `matches DEX class prefix, string constants, and method references in synthetic DEX`() {
        val voipQuery = ChartDexClassQuery(
            name = ChartDexNameMatcher("starts_with", "Lcom/voip/service/"),
        )
        val fairMemQuery = ChartDexClassQuery(
            stringConstants = listOf("itgsa.intent.action.TRIM", "itgsa.intent.action.KILL"),
            methodReferences = listOf(
                ChartMethodReference(
                    definingClass = "Landroid/content/IntentFilter;",
                    name = "<init>",
                    parameterTypes = listOf("Ljava/lang/String;"),
                ),
            ),
        )
        val unmatchedQuery = ChartDexClassQuery(
            name = ChartDexNameMatcher("equal", "Lcom/os/widget/SecurityPasteView;"),
        )

        val dexBytes = buildSyntheticDexWithMethodRef()
        val matched = DexPackageScanner.matchQueriesInDexBytes(
            bytes = dexBytes,
            queries = listOf(voipQuery, fairMemQuery, unmatchedQuery),
        )

        assertTrue(voipQuery in matched)
        assertTrue(fairMemQuery in matched)
        assertFalse(unmatchedQuery in matched)
    }

    private fun buildSyntheticAxml(
        receiverAction: String,
        enableOnBack: Boolean,
        obfuscateNameAttr: Boolean = false,
    ): ByteArray {
        val androidNs = "http://schemas.android.com/apk/res/android"
        val pool = listOf(
            androidNs,                        // 0
            "manifest",                       // 1
            "application",                    // 2
            "enableOnBackInvokedCallback",    // 3
            "receiver",                       // 4
            "intent-filter",                  // 5
            "action",                         // 6
            if (obfuscateNameAttr) "" else "name", // 7
            receiverAction,                   // 8
        )

        val stringPoolChunk = buildUtf8StringPoolChunk(pool)
        val resMapChunk = buildResourceMapChunk(IntArray(pool.size) { idx -> if (idx == 7) 0x01010003 else 0 })
        val body = ByteArrayOutputStream()
        body.write(stringPoolChunk)
        if (obfuscateNameAttr) body.write(resMapChunk)
        body.write(buildStartElementChunk(nameIdx = 1, attrs = emptyList()))
        body.write(
            buildStartElementChunk(
                nameIdx = 2,
                attrs = listOf(AxmlAttr(nsIdx = 0, nameIdx = 3, rawValIdx = -1, type = 0x12, data = if (enableOnBack) -1 else 0)),
            ),
        )
        body.write(buildStartElementChunk(nameIdx = 4, attrs = emptyList()))
        body.write(buildStartElementChunk(nameIdx = 5, attrs = emptyList()))
        body.write(
            buildStartElementChunk(
                nameIdx = 6,
                attrs = listOf(AxmlAttr(nsIdx = if (obfuscateNameAttr) -1 else 0, nameIdx = 7, rawValIdx = 8, type = 0x03, data = 8)),
            ),
        )
        body.write(buildEndElementChunk(nameIdx = 6))
        body.write(buildEndElementChunk(nameIdx = 5))
        body.write(buildEndElementChunk(nameIdx = 4))
        body.write(buildEndElementChunk(nameIdx = 2))
        body.write(buildEndElementChunk(nameIdx = 1))

        val bodyBytes = body.toByteArray()
        val totalSize = 8 + bodyBytes.size
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(0x0003.toShort()) // RES_XML_TYPE
        out.putShort(8.toShort())
        out.putInt(totalSize)
        out.put(bodyBytes)
        return out.array()
    }

    private fun buildResourceMapChunk(ids: IntArray): ByteArray {
        val chunkSize = 8 + ids.size * 4
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0180.toShort()) // RES_XML_RESOURCE_MAP_TYPE
        buf.putShort(8.toShort())
        buf.putInt(chunkSize)
        ids.forEach { buf.putInt(it) }
        return buf.array()
    }

    private data class AxmlAttr(val nsIdx: Int, val nameIdx: Int, val rawValIdx: Int, val type: Int, val data: Int)

    private fun buildUtf8StringPoolChunk(strings: List<String>): ByteArray {
        val headerSize = 28
        val offsetsSize = strings.size * 4
        val stringsStart = headerSize + offsetsSize
        val offsets = IntArray(strings.size)
        val blob = ByteArrayOutputStream()
        strings.forEachIndexed { i, s ->
            offsets[i] = blob.size()
            val utf8 = s.toByteArray(Charsets.UTF_8)
            blob.write(s.length)
            blob.write(utf8.size)
            blob.write(utf8)
            blob.write(0)
        }
        while (blob.size() % 4 != 0) blob.write(0)
        val dataBytes = blob.toByteArray()
        val chunkSize = stringsStart + dataBytes.size
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0001.toShort()) // RES_STRING_POOL_TYPE
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(strings.size) // stringCount
        buf.putInt(0)            // styleCount
        buf.putInt(0x0100)       // FLAG_UTF8
        buf.putInt(stringsStart)
        buf.putInt(0)            // stylesStart
        offsets.forEach { buf.putInt(it) }
        buf.put(dataBytes)
        return buf.array()
    }

    private fun buildStartElementChunk(nameIdx: Int, attrs: List<AxmlAttr>): ByteArray {
        val headerSize = 16
        val extSize = 20 + attrs.size * 20
        val chunkSize = headerSize + extSize
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0102.toShort()) // RES_XML_START_ELEMENT_TYPE
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(1) // lineNumber
        buf.putInt(-1) // comment
        buf.putInt(-1) // ns
        buf.putInt(nameIdx)
        buf.putShort(20.toShort()) // attributeStart
        buf.putShort(20.toShort()) // attributeSize
        buf.putShort(attrs.size.toShort())
        buf.putShort(0) // idIndex
        buf.putShort(0) // classIndex
        buf.putShort(0) // styleIndex
        for (a in attrs) {
            buf.putInt(a.nsIdx)
            buf.putInt(a.nameIdx)
            buf.putInt(a.rawValIdx)
            buf.putShort(8.toShort()) // Res_value.size
            buf.put(0) // res0
            buf.put(a.type.toByte())
            buf.putInt(a.data)
        }
        return buf.array()
    }

    private fun buildEndElementChunk(nameIdx: Int): ByteArray {
        val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0103.toShort())
        buf.putShort(16.toShort())
        buf.putInt(24)
        buf.putInt(1)
        buf.putInt(-1)
        buf.putInt(-1)
        buf.putInt(nameIdx)
        return buf.array()
    }

    private fun buildSyntheticDexWithMethodRef(): ByteArray {
        val strings = listOf(
            "Lcom/voip/service/VoipService;",     // 0
            "Landroid/content/IntentFilter;",     // 1
            "Ljava/lang/String;",                 // 2
            "V",                                  // 3
            "<init>",                             // 4
            "itgsa.intent.action.TRIM",           // 5
        )
        // types: 0 -> str 0, 1 -> str 1, 2 -> str 2, 3 -> str 3
        val types = intArrayOf(0, 1, 2, 3)

        val headerSize = 112
        val stringIdsOff = headerSize
        val typeIdsOff = stringIdsOff + strings.size * 4
        val protoIdsOff = typeIdsOff + types.size * 4
        val methodIdsOff = protoIdsOff + 12 // 1 proto
        val classDefsOff = methodIdsOff + 8 // 1 method
        val typeListOff = classDefsOff + 32 // 1 class_def
        val stringDataBase = typeListOff + 8 // size(4) + 1 u16(2) + pad(2)

        val stringDataOffsets = IntArray(strings.size)
        val stringBlob = ByteArrayOutputStream()
        strings.forEachIndexed { idx, s ->
            stringDataOffsets[idx] = stringDataBase + stringBlob.size()
            stringBlob.write(s.length)
            stringBlob.write(s.toByteArray(Charsets.UTF_8))
            stringBlob.write(0)
        }

        val totalSize = stringDataBase + stringBlob.size()
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(byteArrayOf(0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x35, 0x00))
        buf.putInt(32, totalSize)
        buf.putInt(36, headerSize)
        buf.putInt(56, strings.size)
        buf.putInt(60, stringIdsOff)
        buf.putInt(64, types.size)
        buf.putInt(68, typeIdsOff)
        buf.putInt(72, 1) // proto_ids_size
        buf.putInt(76, protoIdsOff)
        buf.putInt(88, 1) // method_ids_size
        buf.putInt(92, methodIdsOff)
        buf.putInt(96, 1) // class_defs_size
        buf.putInt(100, classDefsOff)

        buf.position(stringIdsOff)
        stringDataOffsets.forEach { buf.putInt(it) }

        buf.position(typeIdsOff)
        types.forEach { buf.putInt(it) }

        // proto 0: shorty=3("V"), return_type=3("V"), parameters_off=typeListOff
        buf.position(protoIdsOff)
        buf.putInt(3)
        buf.putInt(3)
        buf.putInt(typeListOff)

        // method 0: class_idx=1(IntentFilter), proto_idx=0, name_idx=4("<init>")
        buf.position(methodIdsOff)
        buf.putShort(1.toShort())
        buf.putShort(0.toShort())
        buf.putInt(4)

        // class_def 0: class_idx=0(VoipService)
        buf.position(classDefsOff)
        buf.putInt(0)
        repeat(7) { buf.putInt(0) }

        // type_list: 1 param -> type_idx=2 (Ljava/lang/String;)
        buf.position(typeListOff)
        buf.putInt(1)
        buf.putShort(2.toShort())
        buf.putShort(0)

        buf.position(stringDataBase)
        buf.put(stringBlob.toByteArray())
        return buf.array()
    }
}
