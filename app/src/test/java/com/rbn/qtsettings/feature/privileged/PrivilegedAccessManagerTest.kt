package com.rbn.qtsettings.feature.privileged

import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessManager
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessSettings
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedResult
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedRunner
import com.rbn.qtsettings.feature.privileged.domain.isAccessFailure
import com.rbn.qtsettings.platform.privileged.PrivilegedServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PrivilegedAccessManagerTest {
    private class Settings(override var method: PrivilegedMethod? = null) : PrivilegedAccessSettings
    private class Runner : PrivilegedRunner {
        var result: PrivilegedResult = PrivilegedResult.Success(1)
        var gate: CompletableDeferred<Unit>? = null
        val requests = mutableListOf<Triple<PrivilegedMethod, String, Int>>()
        override suspend fun run(method: PrivilegedMethod, operation: String, argument: Int): PrivilegedResult {
            requests += Triple(method, operation, argument)
            val answer = result
            gate?.await()
            return answer
        }
    }

    @Test fun probeIsFeatureIndependent_andMatchesThePrivilegedServer() = runBlocking {
        val runner = Runner()
        val manager = PrivilegedAccessManager(Settings(PrivilegedMethod.Shizuku), runner)
        assertTrue(manager.verify().usable)
        // Literal wire values: the probe must not depend on any tile's operation.
        assertEquals(listOf(Triple(PrivilegedMethod.Shizuku, "access_probe", 0)), runner.requests)
        assertEquals("access_probe", PrivilegedServer.ACCESS_PROBE)
        assertEquals(1, PrivilegedServer.PROBE_GRANTED)
    }

    @Test fun withoutMethodNothingIsProbed() = runBlocking {
        val runner = Runner()
        val manager = PrivilegedAccessManager(Settings(), runner)
        assertEquals(PrivilegedFailure.SetupRequired, manager.verify().failure)
        assertTrue(runner.requests.isEmpty())
    }

    @Test fun chosenMethodIsPersisted_butNeverItsVerdict() = runBlocking {
        val settings = Settings()
        val manager = PrivilegedAccessManager(settings, Runner())
        manager.select(PrivilegedMethod.Root)
        assertEquals(PrivilegedMethod.Root, settings.method)
        assertTrue(manager.verify().usable)
        val restarted = PrivilegedAccessManager(settings, Runner()).state.value
        assertEquals(PrivilegedMethod.Root, restarted.method)
        assertFalse(restarted.verified)
        assertNull("Unchecked, not failed", restarted.failure)
    }

    @Test fun failuresMapToAccessFailures_only() = runBlocking {
        val runner = Runner()
        val manager = PrivilegedAccessManager(Settings(PrivilegedMethod.Root), runner)
        runner.result = PrivilegedResult.Failure(PrivilegedFailure.RootDenied)
        assertEquals(PrivilegedFailure.RootDenied, manager.verify().failure)
        // An app-uid answer is no privilege, whatever the transport claims.
        runner.result = PrivilegedResult.Success(0)
        assertEquals(PrivilegedFailure.RootDenied, manager.verify().failure)
        // An outdated helper that does not know the probe is a connection problem, not a device limit.
        runner.result = PrivilegedResult.Failure(PrivilegedFailure.Unsupported)
        assertEquals(PrivilegedFailure.ConnectionFailed, manager.verify().failure)
        assertTrue(PrivilegedFailure.entries.filter { it.isAccessFailure }.none {
            it == PrivilegedFailure.Unsupported || it == PrivilegedFailure.VerificationFailed })
        runner.result = PrivilegedResult.Success(1)
        assertTrue(manager.verify().usable)
    }

    @Test fun switchingMethodsInvalidatesTheVerdict_andDiscardsTheOldProbe() = runBlocking {
        val runner = Runner().apply { gate = CompletableDeferred() }
        val manager = PrivilegedAccessManager(Settings(PrivilegedMethod.Shizuku), runner)
        val changes = mutableListOf<PrivilegedMethod?>()
        manager.observe { changes += manager.state.value.method }
        val stale = async(start = CoroutineStart.UNDISPATCHED) { manager.verify() }
        assertTrue(manager.state.value.checking)
        manager.select(PrivilegedMethod.Root)
        assertFalse("The new method has no running check", manager.state.value.checking)
        runner.gate!!.complete(Unit)
        stale.await()
        assertEquals(PrivilegedMethod.Root, manager.state.value.method)
        assertFalse("A Shizuku answer must not verify root", manager.state.value.verified)
        assertTrue(changes.contains(PrivilegedMethod.Root))
        runner.gate = null
        assertTrue(manager.verify().usable)
    }

    @Test fun binderDeathInvalidatesEvenAnAlreadyRunningProbe() = runBlocking {
        val runner = Runner().apply { gate = CompletableDeferred() }
        val manager = PrivilegedAccessManager(Settings(PrivilegedMethod.Shizuku), runner)
        val probe = async(start = CoroutineStart.UNDISPATCHED) { manager.verify() }
        manager.onAccessLost(PrivilegedMethod.Shizuku, PrivilegedFailure.ShizukuStopped)
        runner.gate!!.complete(Unit)
        assertEquals(PrivilegedFailure.ShizukuStopped, probe.await().failure)
        assertFalse(manager.state.value.checking)
        assertFalse(manager.state.value.usable)
    }

    @Test fun cancelledProbeKeepsThePreviousVerdict() = runBlocking {
        val runner = Runner()
        val manager = PrivilegedAccessManager(Settings(PrivilegedMethod.Root), runner)
        manager.verify()
        runner.gate = CompletableDeferred()
        launch(start = CoroutineStart.UNDISPATCHED) { manager.verify() }.cancelAndJoin()
        assertFalse(manager.state.value.checking)
        assertTrue(manager.state.value.usable)
    }

    @Test fun featureResultsAreEvidence_butCapabilityFailuresAreNot() {
        val manager = PrivilegedAccessManager(Settings(PrivilegedMethod.Shizuku), Runner())
        manager.report(PrivilegedMethod.Shizuku, null)
        assertTrue(manager.state.value.usable)
        manager.report(PrivilegedMethod.Shizuku, PrivilegedFailure.Unsupported)
        manager.report(PrivilegedMethod.Shizuku, PrivilegedFailure.VerificationFailed)
        assertTrue(manager.state.value.usable)
        manager.report(PrivilegedMethod.Root, PrivilegedFailure.RootDenied) // Another method's answer.
        assertTrue(manager.state.value.usable)
        manager.report(PrivilegedMethod.Shizuku, PrivilegedFailure.ShizukuPermission)
        assertEquals(PrivilegedFailure.ShizukuPermission, manager.state.value.failure)
        assertFalse(manager.state.value.verified)
    }

    @Test fun shizukuLifecycleFailsAndClearsWithoutProbing() {
        val runner = Runner()
        val manager = PrivilegedAccessManager(Settings(PrivilegedMethod.Shizuku), runner)
        var notified = 0
        manager.observe { notified++ }
        manager.onAccessMayHaveChanged(PrivilegedMethod.Shizuku)
        assertEquals("Nothing to clear on a fresh start", 0, notified)
        manager.onAccessLost(PrivilegedMethod.Shizuku, PrivilegedFailure.ShizukuStopped)
        assertEquals(PrivilegedFailure.ShizukuStopped, manager.state.value.failure)
        manager.onAccessLost(PrivilegedMethod.Root, PrivilegedFailure.RootDenied)
        assertEquals(PrivilegedFailure.ShizukuStopped, manager.state.value.failure)
        manager.onAccessMayHaveChanged(PrivilegedMethod.Shizuku)
        assertNull(manager.state.value.failure)
        assertFalse(manager.state.value.verified)
        assertEquals(2, notified)
        assertTrue(runner.requests.isEmpty())
    }

    @Test fun reselectingTheSameMethodKeepsItsVerdict() = runBlocking {
        val manager = PrivilegedAccessManager(Settings(PrivilegedMethod.Root), Runner())
        manager.verify()
        manager.select(PrivilegedMethod.Root)
        assertTrue(manager.state.value.usable)
    }
}
