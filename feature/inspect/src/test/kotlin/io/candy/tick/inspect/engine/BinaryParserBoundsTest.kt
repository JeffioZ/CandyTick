package io.candy.tick.inspect.engine

import io.candy.tick.inspect.rules.ChartDexClassQuery
import io.candy.tick.inspect.rules.ChartMethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BinaryParserBoundsTest {

    @Test
    fun `AxmlManifestReader safely handles Int MAX_VALUE chunkSize overflow without crashing`() {
        // RES_XML_TYPE header (8 bytes) + chunk with chunkSize = Int.MAX_VALUE
        val buf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0003) // RES_XML_TYPE
        buf.putShort(8)      // fileHeaderSize
        buf.putInt(32)       // fileSize
        buf.putShort(0x0001) // RES_STRING_POOL_TYPE
        buf.putShort(28)     // headerSize
        buf.putInt(Int.MAX_VALUE) // overflows pos + chunkSize in 32-bit Int

        val signals = AxmlManifestReader.parse(buf.array())
        assertEquals(ManifestSignals(), signals)
    }

    @Test
    fun `AxmlManifestReader safely handles negative stringsStart and UTF-16 charLen overflow`() {
        val chunkSize = 48
        val buf = ByteBuffer.allocate(8 + chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x0003)
        buf.putShort(8)
        buf.putInt(8 + chunkSize)

        // StringPool chunk with invalid negative stringsStart
        buf.putShort(0x0001)
        buf.putShort(28)
        buf.putInt(chunkSize)
        buf.putInt(1)      // stringCount
        buf.putInt(0)      // styleCount
        buf.putInt(0)      // flags (UTF-16)
        buf.putInt(-100)   // invalid negative stringsStart
        buf.putInt(0)      // stylesStart

        assertEquals(ManifestSignals(), AxmlManifestReader.parse(buf.array()))

        // Valid stringsStart, but UTF-16 extended charLen >= 0x4000_0000 (charLen * 2 overflows 32-bit Int)
        val buf2 = ByteBuffer.allocate(8 + chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf2.putShort(0x0003)
        buf2.putShort(8)
        buf2.putInt(8 + chunkSize)
        buf2.putShort(0x0001)
        buf2.putShort(28)
        buf2.putInt(chunkSize)
        buf2.putInt(1)     // stringCount
        buf2.putInt(0)     // styleCount
        buf2.putInt(0)     // flags (UTF-16)
        buf2.putInt(32)    // stringsStart = 28 + 4
        buf2.putInt(0)     // stylesStart
        buf2.putInt(0)     // offset[0] = 0
        buf2.putShort(0xC000.toShort()) // high bit set -> extended length 0x4000_0000
        buf2.putShort(0x0000)

        assertEquals(ManifestSignals(), AxmlManifestReader.parse(buf2.array()))
    }

    @Test
    fun `DexPackageScanner safely handles Int MAX_VALUE paramsOff overflow`() {
        val size = 256
        val buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        // DEX magic "dex\n035\0"
        buf.put("dex\n035\u0000".toByteArray(Charsets.US_ASCII))
        buf.position(56)
        buf.putInt(1)    // string_ids_size
        buf.putInt(112)  // string_ids_off
        buf.putInt(1)    // type_ids_size
        buf.putInt(116)  // type_ids_off
        buf.putInt(1)    // proto_ids_size
        buf.putInt(120)  // proto_ids_off (12 bytes: 120..131)
        buf.position(88)
        buf.putInt(1)    // method_ids_size
        buf.putInt(132)  // method_ids_off (8 bytes: 132..139)

        // string_ids[0] -> offset 160 ("foo")
        buf.putInt(112, 160)
        // type_ids[0] -> string 0
        buf.putInt(116, 0)
        // proto_ids[0]: shortyIdx=0, returnTypeIdx=0, parametersOff = Int.MAX_VALUE - 1 (overflows paramsOff + 4)
        buf.putInt(120, 0)
        buf.putInt(124, 0)
        buf.putInt(128, Int.MAX_VALUE - 1)
        // method_ids[0]: classIdx=0, protoIdx=0, nameIdx=0
        buf.putShort(132, 0)
        buf.putShort(134, 0)
        buf.putInt(136, 0)
        // string data at 160: uleb128 len=3, "foo\0"
        buf.put(160, 3)
        buf.put(161, 'f'.code.toByte())
        buf.put(162, 'o'.code.toByte())
        buf.put(163, 'o'.code.toByte())
        buf.put(164, 0)

        val query = ChartDexClassQuery(
            methodReferences = listOf(
                ChartMethodReference(
                    definingClass = "foo",
                    name = "foo",
                    parameterTypes = listOf("I"),
                ),
            ),
        )
        val matched = DexPackageScanner.matchQueriesInDexBytes(buf.array(), setOf(query))
        assertTrue(matched.isEmpty())
    }
}
