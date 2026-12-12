package com.rbn.qtsettings.feature.wifiscan

import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessManager
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedAccessSettings
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedFailure
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedMethod
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedResult
import com.rbn.qtsettings.feature.privileged.domain.PrivilegedRunner
import com.rbn.qtsettings.feature.wifiscan.domain.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class ScanThrottleActionsTest {
    private class Preferences : ScanThrottlePreferences, PrivilegedAccessSettings {
        override var method: PrivilegedMethod? = null
        override var requireUnlock = true
    }
    /** The feature never probes; its own reads and writes are its evidence about access. */
    private object NoProbe : PrivilegedRunner {
        override suspend fun run(method: PrivilegedMethod, operation: String, argument: Int): PrivilegedResult =
            error("The tile must not run the access probe")
    }
    private class Gateway(override val supported: Boolean = true) : ScanThrottleGateway {
        var enabled = true
        var failure: PrivilegedFailure? = null
        var writeFailure: PrivilegedFailure? = null
        var writes = 0
        var applies = true
        var gate: CompletableDeferred<Unit>? = null
        var writeGate: CompletableDeferred<Unit>? = null
        val methods = mutableListOf<PrivilegedMethod>()
        /** Whether the platform lets any app read the value. [methods] counts privileged use only. */
        var peekable = false
        var peekGate: CompletableDeferred<Unit>? = null
        override suspend fun peek(): Boolean? {
            peekGate?.await()
            return enabled.takeIf { peekable }
        }
        override suspend fun read(method: PrivilegedMethod): ScanThrottleResult {
            methods += method
            val result = failure?.let { ScanThrottleResult.Failure(it) } ?: ScanThrottleResult.Success(enabled)
            gate?.await()
            return result
        }
        override suspend fun write(method: PrivilegedMethod, enabled: Boolean): ScanThrottleResult {
            methods += method
            writes++
            writeFailure?.let { return ScanThrottleResult.Failure(it) }
            if (applies) this.enabled = enabled
            writeGate?.await() // The system already changed; the answer is still on its way.
            return ScanThrottleResult.Success(this.enabled)
        }
    }

    private class Setup(method: PrivilegedMethod?, val gateway: Gateway = Gateway()) {
        val prefs = Preferences().apply { this.method = method }
        val access = PrivilegedAccessManager(prefs, NoProbe)
        val actions = ScanThrottleActions(prefs, access, gateway)
    }

    @Test fun unconfiguredTileDoesNotAcquirePrivileges_andReadinessIsNotPersisted() = runBlocking {
        val setup = Setup(null)
        val actions = setup.actions
        actions.refresh(); actions.toggle()
        assertTrue(setup.gateway.methods.isEmpty())
        assertFalse(actions.state.value.ready)
        assertEquals(PrivilegedFailure.SetupRequired, actions.state.value.failure)
        setup.access.select(PrivilegedMethod.Root)
        actions.requireUnlock(false)
        actions.refresh()
        assertTrue(actions.state.value.ready)
        assertTrue("A successful read verifies the shared access", setup.access.state.value.usable)
        val recreated = ScanThrottleActions(setup.prefs, PrivilegedAccessManager(setup.prefs, NoProbe), setup.gateway)
        assertEquals(PrivilegedMethod.Root, recreated.state.value.method)
        assertFalse(recreated.state.value.requireUnlock)
        assertFalse(recreated.state.value.ready)
        assertFalse(recreated.state.value.access.verified)
        assertNull(recreated.state.value.enabled)
    }

    @Test fun toggleReadsCurrentSystemValue_andRejectsAnUnappliedWrite() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku)
        val (actions, gateway) = setup.actions to setup.gateway
        actions.refresh()
        gateway.enabled = false // Changed in Developer options since the tile was rendered.
        actions.toggle()
        assertTrue(actions.state.value.enabled == true)
        gateway.applies = false
        actions.toggle()
        assertEquals(PrivilegedFailure.VerificationFailed, actions.state.value.failure)
        assertFalse(actions.state.value.ready)
        assertNull(actions.state.value.enabled)
        // The helper answered, so access itself still works: only this control failed.
        assertTrue(setup.access.state.value.usable)
        assertEquals(PrivilegedFailure.VerificationFailed, actions.state.value.capabilityFailure)
    }

    @Test fun lostAccessClearsReadyState_preventsWrites_andCanRecover() = runBlocking {
        for ((method, failure) in listOf(PrivilegedMethod.Root to PrivilegedFailure.RootDenied,
            PrivilegedMethod.Shizuku to PrivilegedFailure.ShizukuStopped,
            PrivilegedMethod.Shizuku to PrivilegedFailure.ShizukuPermission)) {
            val setup = Setup(method)
            val (actions, gateway) = setup.actions to setup.gateway
            actions.refresh()
            assertTrue(actions.state.value.ready)
            gateway.failure = failure
            actions.toggle()
            assertEquals(failure, actions.state.value.failure)
            assertEquals("Access failures belong to the shared access", failure, setup.access.state.value.failure)
            assertNull(actions.state.value.capabilityFailure)
            assertNull(actions.state.value.enabled)
            assertEquals(0, gateway.writes)
            gateway.failure = null
            actions.refresh()
            assertTrue(actions.state.value.ready)
            assertTrue(setup.access.state.value.usable)
        }
    }

    @Test fun failedWriteClearsVerifiedState_returnsTheFailure_andAllowsRetry() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku)
        val (actions, gateway) = setup.actions to setup.gateway
        actions.refresh()
        assertTrue(actions.state.value.ready)
        // Reading can succeed just before access disappears or the write times out.
        gateway.writeFailure = PrivilegedFailure.TimedOut
        assertEquals(ScanThrottleResult.Failure(PrivilegedFailure.TimedOut), actions.set(false))
        assertEquals(1, gateway.writes)
        assertEquals(PrivilegedFailure.TimedOut, actions.state.value.failure)
        assertNull(actions.state.value.enabled)
        assertFalse(actions.state.value.ready)
        assertFalse(actions.state.value.busy)
        gateway.writeFailure = null
        assertEquals(ScanThrottleResult.Success(false), actions.set(false))
        assertEquals(2, gateway.writes)
        assertTrue(actions.state.value.ready)
        assertNull(actions.state.value.failure)
    }

    @Test fun rapidTapsDoNotQueueToggles() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku, Gateway().apply { gate = CompletableDeferred() })
        val (actions, gateway) = setup.actions to setup.gateway
        val first = launch(start = CoroutineStart.UNDISPATCHED) { actions.toggle() }
        assertTrue(actions.state.value.busy)
        actions.toggle(); actions.refresh()
        gateway.gate!!.complete(Unit)
        first.join()
        assertEquals(1, gateway.writes)
        assertTrue(gateway.methods.all { it == PrivilegedMethod.Shizuku })
        assertEquals(false, actions.state.value.enabled)
    }

    @Test fun methodChangedElsewhereInvalidatesTheTileAtOnce_andDiscardsTheOldAnswer() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku)
        val (actions, gateway) = setup.actions to setup.gateway
        actions.refresh()
        assertTrue(actions.state.value.ready)
        // Chosen on the shared access page; no check of this tile has run yet.
        setup.access.select(PrivilegedMethod.Root)
        assertEquals(PrivilegedMethod.Root, actions.state.value.method)
        assertNull("A value read through Shizuku says nothing about root", actions.state.value.enabled)
        assertFalse(actions.state.value.ready)
        // A read through the old identity that answers after the switch is not trusted either.
        gateway.gate = CompletableDeferred()
        setup.access.select(PrivilegedMethod.Shizuku)
        val inFlight = launch(start = CoroutineStart.UNDISPATCHED) { actions.refresh() }
        setup.access.select(PrivilegedMethod.Root)
        gateway.gate!!.complete(Unit)
        inFlight.join()
        assertNull(actions.state.value.enabled)
        assertFalse(setup.access.state.value.verified)
        gateway.gate = null
        actions.refresh()
        assertEquals(PrivilegedMethod.Root, gateway.methods.last())
        assertTrue(actions.state.value.ready)
    }

    @Test fun switchingAwayAndBackDuringRead_neverWritesWithStaleAccess() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku, Gateway().apply { gate = CompletableDeferred() })
        val request = async(start = CoroutineStart.UNDISPATCHED) { setup.actions.set(false) }
        setup.access.select(PrivilegedMethod.Root)
        setup.access.select(PrivilegedMethod.Shizuku)
        setup.gateway.gate!!.complete(Unit)
        assertTrue(request.await() is ScanThrottleResult.Failure)
        assertEquals(0, setup.gateway.writes)
        assertFalse(setup.actions.state.value.ready)
    }

    @Test fun accessLostOutsideAnOperationInvalidatesTheTile() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku)
        setup.actions.refresh()
        assertTrue(setup.actions.state.value.ready)
        setup.access.onAccessLost(PrivilegedMethod.Shizuku, PrivilegedFailure.ShizukuStopped)
        assertEquals(PrivilegedFailure.ShizukuStopped, setup.actions.state.value.failure)
        assertNull(setup.actions.state.value.enabled)
        setup.access.onAccessMayHaveChanged(PrivilegedMethod.Shizuku)
        assertNull("Unchecked, not failed", setup.actions.state.value.failure)
        assertFalse(setup.actions.state.value.ready)
    }

    @Test fun accessLossDuringAnInFlightReadIsRecheckedBeforeReportingReady() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku, Gateway().apply { gate = CompletableDeferred() })
        val (actions, gateway) = setup.actions to setup.gateway
        val first = launch(start = CoroutineStart.UNDISPATCHED) { actions.refresh() }
        gateway.failure = PrivilegedFailure.ShizukuStopped
        actions.refresh() // Binder death while the successful read was already in flight.
        gateway.gate!!.complete(Unit)
        first.join()
        assertEquals(PrivilegedFailure.ShizukuStopped, actions.state.value.failure)
        assertFalse(actions.state.value.ready)
    }

    @Test fun cancelledConnectionDoesNotLeaveTheFeatureBusy() = runBlocking {
        val setup = Setup(PrivilegedMethod.Root, Gateway().apply { gate = CompletableDeferred() })
        val (actions, gateway) = setup.actions to setup.gateway
        val job = launch(start = CoroutineStart.UNDISPATCHED) { actions.refresh() }
        job.cancelAndJoin()
        assertFalse(actions.state.value.busy)
        assertFalse(actions.state.value.ready)
        gateway.gate = null
        actions.refresh()
        assertTrue(actions.state.value.ready)
    }

    @Test fun cancelledWriteForgetsTheLastVerifiedValue() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku)
        val (actions, gateway) = setup.actions to setup.gateway
        actions.refresh()
        assertEquals(true, actions.state.value.enabled)
        gateway.writeGate = CompletableDeferred()
        val write = launch(start = CoroutineStart.UNDISPATCHED) { actions.toggle() }
        assertEquals(1, gateway.writes)
        write.cancelAndJoin() // For example the tile service was destroyed mid-write.
        assertFalse(actions.state.value.busy)
        assertNull("Android may already have switched", actions.state.value.enabled)
        assertFalse(actions.state.value.ready)
        gateway.writeGate = null
        actions.refresh()
        assertEquals(false, actions.state.value.enabled)
    }

    @Test fun cancelledReadKeepsTheLastVerifiedValue() = runBlocking {
        val setup = Setup(PrivilegedMethod.Root)
        setup.actions.refresh()
        setup.gateway.gate = CompletableDeferred()
        launch(start = CoroutineStart.UNDISPATCHED) { setup.actions.refresh() }.cancelAndJoin()
        assertEquals(true, setup.actions.state.value.enabled)
    }

    @Test fun chosenMethodIsUnverifiedRatherThanFailed_untilTheFirstCheck() {
        val actions = Setup(PrivilegedMethod.Root).actions
        assertNull(actions.state.value.failure)
        assertFalse(actions.state.value.ready)
    }

    @Test fun unsupportedDeviceNeedsNoSetup_andNeverAcquiresPrivileges() = runBlocking {
        val setup = Setup(null, Gateway(supported = false))
        assertEquals(PrivilegedFailure.Unsupported, setup.actions.state.value.failure)
        assertEquals(ScanThrottleResult.Failure(PrivilegedFailure.Unsupported), setup.actions.set(true))
        setup.access.select(PrivilegedMethod.Root)
        setup.actions.refresh()
        assertEquals(PrivilegedFailure.Unsupported, setup.actions.state.value.failure)
        assertTrue(setup.gateway.methods.isEmpty())
    }

    @Test fun namedStateWritesOnlyWhenNeeded_andWaitsForARunningCheck() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku, Gateway().apply { gate = CompletableDeferred() })
        val (actions, gateway) = setup.actions to setup.gateway
        val check = launch(start = CoroutineStart.UNDISPATCHED) { actions.refresh() }
        // A shortcut is an explicit request: it queues behind the check instead of being dropped.
        val shortcut = async(start = CoroutineStart.UNDISPATCHED) { actions.set(false) }
        gateway.gate!!.complete(Unit)
        check.join()
        assertEquals(ScanThrottleResult.Success(false), shortcut.await())
        assertEquals(1, gateway.writes)
        assertEquals(ScanThrottleResult.Success(false), actions.set(false))
        assertEquals("No write when the state already holds", 1, gateway.writes)
    }

    @Test fun refreshQueuedDuringAFailedWrite_updatesStateButKeepsTheWriteFailure() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku,
            Gateway().apply { gate = CompletableDeferred(); writeFailure = PrivilegedFailure.TimedOut })
        val (actions, gateway) = setup.actions to setup.gateway
        val set = async(start = CoroutineStart.UNDISPATCHED) { actions.set(false) }
        actions.refresh() // For example a Shizuku access change while the write runs.
        gateway.gate!!.complete(Unit)
        assertEquals(ScanThrottleResult.Failure(PrivilegedFailure.TimedOut), set.await())
        assertEquals(true, actions.state.value.enabled)
        assertNull(actions.state.value.failure)
    }

    @Test fun rootLooksWithoutAcquiringPrivileges_andOnlyAWriteProvesAccess() = runBlocking {
        val setup = Setup(PrivilegedMethod.Root, Gateway().apply { peekable = true })
        val (actions, gateway) = setup.actions to setup.gateway
        actions.refresh()
        assertTrue(actions.state.value.ready)
        assertEquals(true, actions.state.value.enabled)
        assertTrue("Showing the tile must not start the root helper", gateway.methods.isEmpty())
        assertFalse("A value any app may read proves nothing about root", setup.access.state.value.verified)
        assertEquals(ScanThrottleResult.Success(true), actions.set(true))
        assertTrue("Nothing to change, so no root either", gateway.methods.isEmpty())
        gateway.enabled = false // Changed in Developer options since the tile was rendered.
        actions.toggle()
        assertEquals("Root is used for the write alone", listOf(PrivilegedMethod.Root), gateway.methods)
        assertEquals(true, actions.state.value.enabled)
        assertTrue(setup.access.state.value.usable)
    }

    @Test fun lookingWithoutPrivilegesNeverShowsTheTileBusy_butTheWriteDoes() = runBlocking {
        val setup = Setup(PrivilegedMethod.Root,
            Gateway().apply { peekable = true; peekGate = CompletableDeferred(); writeGate = CompletableDeferred() })
        val (actions, gateway) = setup.actions to setup.gateway
        val toggle = launch(start = CoroutineStart.UNDISPATCHED) { actions.toggle() }
        assertFalse(actions.state.value.busy)
        gateway.peekGate!!.complete(Unit)
        while (gateway.writes == 0) yield()
        assertTrue(actions.state.value.busy)
        gateway.writeGate!!.complete(Unit)
        toggle.join()
        assertFalse(actions.state.value.busy)
        assertEquals(false, actions.state.value.enabled)
    }

    @Test fun rootIsAskedAgainAfterItFailed_soTheTileRecoversByItself() = runBlocking {
        val setup = Setup(PrivilegedMethod.Root,
            Gateway().apply { peekable = true; writeFailure = PrivilegedFailure.RootDenied })
        val (actions, gateway) = setup.actions to setup.gateway
        actions.refresh()
        actions.toggle()
        assertEquals(PrivilegedFailure.RootDenied, actions.state.value.failure)
        assertFalse(actions.state.value.ready)
        // Still denied: a value read without root must not make the tile look usable again.
        gateway.failure = PrivilegedFailure.RootDenied
        actions.refresh()
        assertEquals(PrivilegedFailure.RootDenied, actions.state.value.failure)
        assertFalse(actions.state.value.ready)
        // Granted in the root manager meanwhile: the next look goes through root and finds out.
        gateway.failure = null
        val privilegedUses = gateway.methods.size
        actions.refresh()
        assertEquals(privilegedUses + 1, gateway.methods.size)
        assertTrue(actions.state.value.ready)
        assertTrue(setup.access.state.value.usable)
        actions.refresh()
        assertEquals("Working root is left alone again", privilegedUses + 1, gateway.methods.size)
    }

    @Test fun shizukuKeepsReadingThroughItsHelper_whichNoticesAStoppedShizukuBeforeTheTap() = runBlocking {
        val setup = Setup(PrivilegedMethod.Shizuku, Gateway().apply { peekable = true })
        val (actions, gateway) = setup.actions to setup.gateway
        actions.refresh()
        assertEquals(listOf(PrivilegedMethod.Shizuku), gateway.methods)
        assertTrue(setup.access.state.value.usable)
        gateway.failure = PrivilegedFailure.ShizukuStopped
        actions.refresh()
        assertEquals(PrivilegedFailure.ShizukuStopped, actions.state.value.failure)
    }

    @Test fun namedStateWithoutMethodAsksForSetup() = runBlocking {
        val setup = Setup(null)
        assertEquals(ScanThrottleResult.Failure(PrivilegedFailure.SetupRequired), setup.actions.set(true))
        assertTrue(setup.gateway.methods.isEmpty())
    }
}
