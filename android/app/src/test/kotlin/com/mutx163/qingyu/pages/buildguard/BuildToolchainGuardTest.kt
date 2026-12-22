package com.mutx163.qingyu.pages.buildguard

import com.mutx163.qingyu.testutil.assertSourceContains
import com.mutx163.qingyu.testutil.assertSourceLacks
import com.mutx163.qingyu.testutil.readSourceNormalized
import com.mutx163.qingyu.testutil.stripKotlinComments
import org.junit.Test

class BuildToolchainGuardTest {

    @Test
    fun `构建镜像保留 Android 基底但不再安装无用的 Flutter SDK`() {
        val docker = readSourceNormalized("Dockerfile").replace(Regex("(?m)^[ \\t]*#.*$"), "")
        assertSourceContains(docker, "FROM ghcr.io/cirruslabs/flutter:", "Dockerfile")
        assertSourceContains(docker, "ARG PWSH_VERSION=", "Dockerfile")
        assertSourceContains(docker, "python3-yaml", "Dockerfile")
        for (obsolete in listOf("FLUTTER_VERSION", "flutter_linux_", "flutter precache", "flutter --version", "dart --version")) {
            assertSourceLacks(docker, obsolete, "Dockerfile")
        }
    }

    @Test
    fun `GitHub 发布检查不再依赖 Flutter 版本配置`() {
        val workflow = readSourceNormalized(".github/workflows/android-build.yml").replace(Regex("(?m)^[ \\t]*#.*$"), "")
        assertSourceLacks(workflow, "FLUTTER_STABLE_VERSION", "android-build.yml")
        assertSourceContains(workflow, "Pin crossguard toolchain (pwsh 7 + python 3)", "android-build.yml")
        assertSourceContains(workflow, ":app:testProdDebugUnitTest", "android-build.yml")
    }

    @Test
    fun `CNB 与 GitHub 都必须检查 PowerShell 和 Python 版本`() {
        for (path in listOf(".github/workflows/ci.yml", ".github/workflows/android-build.yml", ".cnb.yml")) {
            val source = readSourceNormalized(path).replace(Regex("(?m)^[ \\t]*#.*$"), "")
            assertSourceContains(source, "command -v pwsh", path)
            assertSourceContains(source, "command -v python3", path)
            assertSourceContains(source, "^PowerShell 7", path)
            assertSourceContains(source, "sys.version_info[:2] >= (3, 11)", path)
        }
    }

    @Test
    fun `构建配置必须声明为单测输入避免修改配置后假跳过`() {
        val gradle = stripKotlinComments(readSourceNormalized("android/app/build.gradle"))
        assertSourceContains(gradle, "withPropertyName('buildToolchainSources')", "app/build.gradle")
        for (path in listOf("../../Dockerfile", "../../.cnb.yml", "../../.github/workflows/ci.yml", "../../.github/workflows/android-build.yml")) {
            assertSourceContains(gradle, "project.file('$path')", "app/build.gradle")
        }
    }
}
