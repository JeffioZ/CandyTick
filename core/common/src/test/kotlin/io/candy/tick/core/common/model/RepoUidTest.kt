package io.candy.tick.core.common.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RepoUidTest {

    @Test
    fun serializesAndParsesGithubUid() {
        val uid = RepoUid.github(42L)
        assertEquals("github:42", uid.serialized)
        assertEquals(uid, RepoUid.parse("github:42"))
    }

    @Test
    fun rejectsMalformedUid() {
        assertNull(RepoUid.parse("no-colon"))
        assertNull(RepoUid.parse(":123"))
        assertNull(RepoUid.parse("github:"))
    }
}
