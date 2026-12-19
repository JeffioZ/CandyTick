package io.candy.tick.inspect.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DexPackageScannerTest {

    @Test
    fun `extracts and normalizes third-party SDK packages while filtering own package and obfuscated roots`() {
        val descriptors = listOf(
            "Lokhttp3/OkHttpClient;",
            "Lokhttp3/internal/http/RealInterceptorChain;",
            "Lcom/bumptech/glide/Glide;",
            "Lcom/google/android/gms/common/GoogleApiAvailability;",
            "Landroidx/compose/runtime/Composer;",
            "Lio/candy/tick/MainActivity;",
            "La/b/ObfuscatedClass;",
            "Ljava/lang/String;",
            "LNoPackageClass;",
        )
        val dexBytes = buildSyntheticDex(descriptors)
        val out = linkedSetOf<String>()

        DexPackageScanner.extractPackagesFromDexBytes(dexBytes, "io.candy.tick", out)

        assertTrue("okhttp3" in out)
        assertTrue("com.bumptech.glide" in out)
        assertTrue("com.google.android.gms" in out)
        assertTrue("androidx.compose" in out)
        assertFalse("io.candy.tick" in out)
        assertFalse("a.b" in out)
        assertFalse("java.lang" in out)
        assertEquals(4, out.size)
    }

    private fun buildSyntheticDex(descriptors: List<String>): ByteArray {
        val headerSize = 112
        val count = descriptors.size
        val stringIdsOff = headerSize
        val typeIdsOff = stringIdsOff + count * 4
        val classDefsOff = typeIdsOff + count * 4
        val stringDataBase = classDefsOff + count * 32

        val stringDataOffsets = IntArray(count)
        val stringBlob = ByteArrayOutputStream()
        descriptors.forEachIndexed { idx, desc ->
            stringDataOffsets[idx] = stringDataBase + stringBlob.size()
            // ULEB128 utf16_size (descriptors here are < 128 ASCII chars)
            stringBlob.write(desc.length)
            stringBlob.write(desc.toByteArray(Charsets.UTF_8))
            stringBlob.write(0)
        }

        val totalSize = stringDataBase + stringBlob.size()
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        // Magic "dex\n035\0"
        buf.put(byteArrayOf(0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x35, 0x00))
        buf.putInt(32, totalSize) // file_size
        buf.putInt(36, headerSize) // header_size
        buf.putInt(56, count) // string_ids_size
        buf.putInt(60, stringIdsOff)
        buf.putInt(64, count) // type_ids_size
        buf.putInt(68, typeIdsOff)
        buf.putInt(96, count) // class_defs_size
        buf.putInt(100, classDefsOff)

        buf.position(stringIdsOff)
        stringDataOffsets.forEach { buf.putInt(it) }

        buf.position(typeIdsOff)
        for (i in 0 until count) {
            buf.putInt(i) // descriptor_idx == i
        }

        buf.position(classDefsOff)
        for (i in 0 until count) {
            buf.putInt(i) // class_idx == i
            repeat(7) { buf.putInt(0) } // remaining 28 bytes of class_def_item
        }

        buf.position(stringDataBase)
        buf.put(stringBlob.toByteArray())
        return buf.array()
    }
}
