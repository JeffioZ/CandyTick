package io.candy.tick.ui.settings

import androidx.annotation.StringRes
import io.candy.tick.R

internal enum class LicenseType(val spdx: String) {
    GPL_3_0("GPL-3.0"),
    APACHE_2_0("Apache-2.0"),
    MIT("MIT"),
    BSD_2_CLAUSE("BSD-2-Clause"),
    ISC("ISC"),
}

internal data class LibraryVersionItem(
    val module: String,
    val version: String,
)

@androidx.compose.runtime.Immutable
internal data class OpenSourceEntry(
    val id: String,
    val name: String,
    @param:StringRes val summaryRes: Int,
    val license: LicenseType? = null,
    val version: String = "",
    val moduleVersions: List<LibraryVersionItem> = emptyList(),
    val sourceSlug: String = "",
    val copyright: String = "",
    val url: String,
    val isSelf: Boolean = false,
    @param:StringRes val creditNoteRes: Int? = null,
)

internal object OpenSourceCatalog {

    private fun versionItem(module: String, version: String): LibraryVersionItem? =
        version.takeIf(String::isNotBlank)?.let { LibraryVersionItem(module = module, version = it) }

    val selfEntry = OpenSourceEntry(
        id = "candytick",
        name = "CandyTick",
        summaryRes = R.string.license_desc_candytick,
        license = LicenseType.GPL_3_0,
        copyright = "Copyright © JeffioZ",
        url = "https://github.com/JeffioZ/CandyTick/blob/main/LICENSE",
        isSelf = true,
    )

    /** 运行时使用的开源项目与静态资源（按名称 A–Z 排序） */
    val libraries: List<OpenSourceEntry> = listOf(
        OpenSourceEntry(
            id = "androidsvg",
            name = "AndroidSVG",
            summaryRes = R.string.license_desc_androidsvg,
            license = LicenseType.APACHE_2_0,
            version = GeneratedDependencyVersions.ANDROIDSVG,
            copyright = "Copyright © Paul LeBeau & AndroidSVG contributors",
            url = "https://github.com/BigBadaboom/androidsvg",
        ),
        OpenSourceEntry(
            id = "androidx",
            name = "AndroidX & Compose",
            summaryRes = R.string.license_desc_androidx,
            license = LicenseType.APACHE_2_0,
            moduleVersions = listOfNotNull(
                versionItem("Compose BOM", GeneratedDependencyVersions.COMPOSE_BOM),
                versionItem("Core KTX", GeneratedDependencyVersions.ANDROIDX_CORE_KTX),
                versionItem("Activity Compose", GeneratedDependencyVersions.ANDROIDX_ACTIVITY_COMPOSE),
                versionItem("Lifecycle", GeneratedDependencyVersions.ANDROIDX_LIFECYCLE),
                versionItem("SplashScreen", GeneratedDependencyVersions.ANDROIDX_SPLASHSCREEN),
                versionItem("ProfileInstaller", GeneratedDependencyVersions.ANDROIDX_PROFILEINSTALLER),
                versionItem("Annotation", GeneratedDependencyVersions.ANDROIDX_ANNOTATION),
            ),
            copyright = "Copyright © The Android Open Source Project",
            url = "https://github.com/androidx/androidx",
        ),
        OpenSourceEntry(
            id = "coil",
            name = "Coil",
            summaryRes = R.string.license_desc_coil,
            license = LicenseType.APACHE_2_0,
            version = GeneratedDependencyVersions.COIL,
            copyright = "Copyright © Coil Contributors",
            url = "https://github.com/coil-kt/coil",
        ),
        OpenSourceEntry(
            id = "jbcrypt",
            name = "jBCrypt",
            summaryRes = R.string.license_desc_jbcrypt,
            license = LicenseType.ISC,
            version = GeneratedDependencyVersions.JBCRYPT,
            copyright = "Copyright © 2006 Damien Miller",
            url = "https://github.com/jeremyh/jBCrypt",
        ),
        OpenSourceEntry(
            id = "kotlin",
            name = "Kotlin & kotlinx",
            summaryRes = R.string.license_desc_kotlin,
            license = LicenseType.APACHE_2_0,
            moduleVersions = listOfNotNull(
                versionItem("Kotlin", GeneratedDependencyVersions.KOTLIN),
                versionItem("Coroutines", GeneratedDependencyVersions.KOTLINX_COROUTINES),
                versionItem("Serialization", GeneratedDependencyVersions.KOTLINX_SERIALIZATION),
            ),
            copyright = "Copyright © JetBrains s.r.o. and Kotlin contributors",
            url = "https://github.com/JetBrains/kotlin",
        ),
        OpenSourceEntry(
            id = "libchecker-rules",
            name = "LibChecker-Rules",
            summaryRes = R.string.license_desc_libchecker_rules,
            license = LicenseType.APACHE_2_0,
            version = "v5",
            copyright = "Copyright © LibChecker Contributors",
            url = "https://github.com/LibChecker/LibChecker-Rules",
        ),
        OpenSourceEntry(
            id = "markdown",
            name = "Markdown Renderer",
            summaryRes = R.string.license_desc_markdown,
            license = LicenseType.APACHE_2_0,
            version = GeneratedDependencyVersions.MARKDOWN,
            copyright = "Copyright © Mike Penz",
            url = "https://github.com/mikepenz/multiplatform-markdown-renderer",
        ),
        OpenSourceEntry(
            id = "miuix",
            name = "Miuix",
            summaryRes = R.string.license_desc_miuix,
            license = LicenseType.APACHE_2_0,
            version = GeneratedDependencyVersions.MIUIX,
            copyright = "Copyright © YuKongA & compose-miuix-ui contributors",
            url = "https://github.com/compose-miuix-ui/miuix",
        ),
        OpenSourceEntry(
            id = "okhttp",
            name = "OkHttp & Okio",
            summaryRes = R.string.license_desc_okhttp,
            license = LicenseType.APACHE_2_0,
            moduleVersions = listOfNotNull(
                versionItem("OkHttp", GeneratedDependencyVersions.OKHTTP),
                versionItem("Okio", GeneratedDependencyVersions.OKIO),
            ),
            copyright = "Copyright © 2019 Square, Inc.",
            url = "https://github.com/square/okhttp",
        ),
        OpenSourceEntry(
            id = "phosphor",
            name = "Phosphor Icons",
            summaryRes = R.string.license_desc_phosphor,
            license = LicenseType.MIT,
            copyright = "Copyright © 2020 Phosphor Icons",
            url = "https://github.com/phosphor-icons/core",
        ),
    )

    /** 协议与实现参考致谢（按名称 A–Z 排序） */
    val credits: List<OpenSourceEntry> = listOf(
        OpenSourceEntry(
            id = "libchecker",
            name = "LibChecker",
            summaryRes = R.string.license_desc_libchecker,
            license = LicenseType.APACHE_2_0,
            version = "2.5.x (256683c)",
            copyright = "Copyright © Absinthe & LibChecker contributors",
            url = "https://github.com/LibChecker/LibChecker",
            creditNoteRes = R.string.license_credit_libchecker_note,
        ),
        OpenSourceEntry(
            id = "obtainium",
            name = "Obtainium",
            summaryRes = R.string.license_desc_obtainium,
            license = LicenseType.GPL_3_0,
            copyright = "Copyright © ImranR98 & Obtainium contributors",
            url = "https://github.com/ImranR98/Obtainium",
            creditNoteRes = R.string.license_credit_obtainium_note,
        ),
        OpenSourceEntry(
            id = "trove",
            name = "Trove",
            summaryRes = R.string.license_desc_trove,
            license = LicenseType.GPL_3_0,
            copyright = "Copyright © BeiChen-CN & Trove contributors",
            url = "https://github.com/BeiChen-CN/Trove",
            creditNoteRes = R.string.license_credit_trove_note,
        ),
    )

    fun findById(id: String): OpenSourceEntry? =
        if (id == selfEntry.id) selfEntry
        else libraries.firstOrNull { it.id == id } ?: credits.firstOrNull { it.id == id }

    fun licenseBody(entry: OpenSourceEntry): String = when (entry.license) {
        LicenseType.GPL_3_0 -> """
            This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

            This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.

            You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
        """.trimIndent()

        LicenseType.APACHE_2_0 -> """
            Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the License. You may obtain a copy of the License at

                https://www.apache.org/licenses/LICENSE-2.0

            Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language governing permissions and limitations under the License.
        """.trimIndent()

        LicenseType.MIT -> """
            Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

            The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

            THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
        """.trimIndent()

        LicenseType.BSD_2_CLAUSE -> """
            All rights reserved.

            Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following conditions are met:

            1. Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.

            2. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.

            THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
        """.trimIndent()

        LicenseType.ISC -> """
            Permission to use, copy, modify, and distribute this software for any purpose with or without fee is hereby granted, provided that the above copyright notice and this permission notice appear in all copies.

            THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
        """.trimIndent()

        null -> ""
    }
}
