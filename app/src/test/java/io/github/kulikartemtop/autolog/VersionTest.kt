package io.github.kulikartemtop.autolog

import org.junit.Test

class VersionTest {
    @Test fun comparisons() {
        check(isNewer("v0.10.0", "0.9.9"))
        check(isNewer("v0.2.1", "0.2.0"))
        check(!isNewer("v0.2.0", "0.2.0"))
        check(!isNewer("v0.1.9", "0.2.0"))
        check(!isNewer("v2.0.0-beta", "0.2.0"))
    }
}
