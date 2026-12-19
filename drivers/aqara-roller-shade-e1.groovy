/**
 * Aqara Roller Shade Driver E1 for Hubitat
 *
 * Model: lumi.curtain.acn002 (ZNJLBL01LM)
 * Version: 0.3.4
 *
 * Copyright 2026 kulfsson (https://github.com/kulfsson/hubitat-aqara-roller-shade-e1)
 *
 * Portions of this work are derived from and/or informed by the
 * "Zigbee - Aqara Smart Curtain Motor" Hubitat driver:
 * Copyright 2020 Markus Liljergren (https://oh-lalabs.com)
 * https://github.com/markus-li/Hubitat
 *
 * The earlier driver also credits/inherits inspiration from shin4299:
 * https://github.com/shin4299/XiaomiSJ
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * v0.3.4 (2026-12-19):
 *   - Maintain a separate raw, reported position and timestamp; never
 *     confuse them with a requested or normalized position.
 *   - Add stepUp()/stepDown() on a 0,30,60,90,100 grid, verified against
 *     TWO consistent fresh E1 position reads before sending any movement.
 *   - Cancel/skips an unsafe directional step if replies conflict, time out,
 *     or if the next reported position contradicts the chosen direction.
 *   - Bound commanded movement state with a 25-second watchdog, fresh read,
 *     and forced running=false after a further 3 seconds.
 *   - Stop treating a single changed position as evidence of motor motion.
 *
 * v0.3.3 (2026-12-07):
 *   - Expose position-only refreshPosition() as a custom command.
 *   - Emit a positionReport event after position/level are updated for every
 *     valid E1 position reply, even if the percentage is unchanged.
 *
 * v0.3.2 (2026-11-01):
 *   - Add SwitchLevel for dimmer-app selection, including Dimmer Button Controller 3.
 *   - Delegate setLevel(level, duration) to existing setPosition control.
 *     Duration is accepted for compatibility; motor travel time is unchanged.
 *   - Keep level synchronized with the normalized reported position.
 *   - Preserve existing WindowShade, Switch, calibration and position mapping.
 *   - Continuous dimming (startLevelChange/stopLevelChange) is not implemented.
 *
 * v0.3.1:
 *   - Normalize the E1's normal +/-1% endpoint rounding back to the requested
 *     Hubitat target (e.g. target 60, device reports 61 -> Hubitat shows 60).
 *   - Keep the last commanded target for later refreshes so a subsequent
 *     device-activity read does not reintroduce the +/-1% display offset.
 *   - Improve passive local-button synchronization by using the age of the
 *     last real position read and reducing the activity-sync throttle to 30 s.
 *
 * E1 protocol notes used by this driver:
 *   - Position: Analog Output 0x000D / Present Value 0x0055 (float)
 *   - Stop: Multistate Output 0x0013 / Present Value 0x0055 = 2
 *   - Manufacturer cluster 0xFCC0, mfg code 0x115F:
 *       0x0400 reverse direction
 *       0x0402 calibration stored
 *       0x0408 motor speed
 *       0x0409 charging state
 *       0x040A battery percentage
 *
 * The E1 does not reliably push authoritative position changes after
 * physical-button operation. This driver uses normal Zigbee/ZDO activity as
 * a low-cost opportunity to actively read the proven 0x000D/0x0055 position.
 */

metadata {
    definition(
        name: "Aqara Roller Shade Driver E1",
        namespace: "kulfsson",
        author: "kulfsson",
        importUrl: "https://raw.githubusercontent.com/kulfsson/hubitat-aqara-roller-shade-e1/main/drivers/aqara-roller-shade-e1.groovy",
        singleThreaded: true
    ) {
        capability "Actuator"
        capability "Sensor"
        capability "WindowShade"
        capability "Switch"
        capability "SwitchLevel"
        capability "Battery"
        capability "Refresh"
        capability "Configuration"
        capability "Initialize"

        attribute "charging", "string"
        attribute "calibrated", "string"
        attribute "motorSpeed", "string"
        attribute "reverseDirection", "string"
        attribute "running", "enum", ["true", "false"]
        attribute "lastCheckin", "string"
        attribute "positionReport", "number"
        attribute "confirmedPosition", "number"
        attribute "confirmedPositionAt", "string"
        attribute "stepStatus", "string"

        command "stop"
        command "setMotorSpeed", [[name: "Speed*", type: "ENUM", constraints: ["low", "medium", "high"]]]
        command "setReverseDirection", [[name: "Direction*", type: "ENUM", constraints: ["normal", "reversed"]]]
        command "refreshAdvanced"
        command "refreshPosition"
        command "stepUp"
        command "stepDown"

        fingerprint(
            profileId: "0104",
            endpointId: "01",
            manufacturer: "LUMI",
            model: "lumi.curtain.acn002",
            deviceJoinName: "Aqara Roller Shade Driver E1"
        )
    }

    preferences {
        input(
            name: "infoLogging",
            type: "bool",
            title: "Enable info logging",
            defaultValue: true
        )
        input(
            name: "invertPosition",
            type: "bool",
            title: "Invert position mapping (enable only if Hubitat 0%/100% are backwards)",
            description: "Off: Aqara 0 -> Hubitat 0, Aqara 100 -> Hubitat 100. On: Aqara 0 -> Hubitat 100, Aqara 100 -> Hubitat 0.",
            defaultValue: false
        )
        input(
            name: "preCommandPositionSync",
            type: "bool",
            title: "Read actual position before Hubitat movement commands",
            description: "Recommended. Corrects stale Hubitat position after the E1 has been operated with its physical buttons. Adds only a short delay before movement.",
            defaultValue: true
        )
        input(
            name: "syncPositionOnHeartbeat",
            type: "bool",
            title: "Sync position on device Zigbee activity",
            description: "Best-effort local-button sync. Uses normal ZDO/network traffic from the E1 as an opportunity to read its real position, throttled to avoid excess battery use.",
            defaultValue: true
        )
        input(
            name: "periodicPositionPolling",
            type: "enum",
            title: "Periodic position polling",
            description: "Optional guaranteed eventual sync after physical-button use. More frequent polling uses more battery. Off is recommended unless you need passive local-button updates.",
            options: [
                "off": "Off",
                "1": "Every 1 minute",
                "5": "Every 5 minutes",
                "15": "Every 15 minutes",
                "30": "Every 30 minutes"
            ],
            defaultValue: "off"
        )
        input(
            name: "debugLogging",
            type: "bool",
            title: "Enable debug logging (automatically disabled after 60 minutes)",
            defaultValue: false
        )
    }
}


/* -------------------------------------------------------------------------- */
/* Lifecycle                                                                   */
/* -------------------------------------------------------------------------- */

void installed() {
    infoLog("installed()")
    restoreCorrectModel()
    initializeStates()
    initialize()
}

void updated() {
    infoLog("updated()")
    restoreCorrectModel()

    if (debugLogging) {
        runIn(3600, "logsOff")
    }

    // Existing v0.3.3 movement state has no timeout; do not trust it.
    recoverLegacyMovementState()
    schedulePeriodicPositionPolling()
    refresh()
}

void initialize() {
    infoLog("initialize()")
    restoreCorrectModel()
    recoverLegacyMovementState()
    schedulePeriodicPositionPolling()
    refresh()
}

void configure() {
    infoLog("configure()")
    restoreCorrectModel()

    /*
     * The E1 reports useful attributes on its own. We intentionally avoid
     * aggressive reporting configuration because this is a battery device.
     */
    refreshAdvanced()
}

void initializeStates() {
    if (device.currentValue("windowShade") == null) {
        sendEvent(name: "windowShade", value: "unknown")
    }
    if (device.currentValue("switch") == null) {
        sendEvent(name: "switch", value: "off")
    }
    if (device.currentValue("running") == null) {
        sendEvent(name: "running", value: "false")
    }
}


/* -------------------------------------------------------------------------- */
/* WindowShade / Switch control                                                */
/* -------------------------------------------------------------------------- */

void open() {
    debugLog("open()")
    setPosition(100)
}

void close() {
    debugLog("close()")
    setPosition(0)
}

void stop() {
    debugLog("stop()")
    sendRollerControl(2) // Stop

    cancelDirectionalStep("stop requested")
    state.pendingTargetPosition = null
    state.awaitingPreCommandSync = false
    unschedule("preCommandSyncFallback")
    clearMovementTracking(false)
    cancelMovementRefreshes()

    runIn(1, "refreshPosition")
    runIn(2, "settleShadeState")
}

void stopPositionChange() {
    stop()
}

void startPositionChange(String direction) {
    debugLog("startPositionChange(${direction})")

    if (direction == "open") {
        open()
    } else if (direction == "close") {
        close()
    }
}

void on() {
    open()
}

void off() {
    close()
}


// Duration is accepted for dimmer-app compatibility; E1 travel time is unchanged.
void setLevel(level, duration = null) {
    setPosition(level)
}

/*
 * Hue button rules should invoke stepUp() for button 2 and stepDown() for
 * button 3. Do not use the old refresh->positionReport->setPosition chain for
 * directional steps: it cannot prove which read produced the reply.
 *
 * The driver deliberately re-reads the E1 twice. A single Zigbee reply is
 * only evidence of an attribute response, not proof of a settled motor.
 * Because Hubitat does not pair these replies with individual read requests
 * in this driver, even two equal replies are best-effort, not a guarantee.
 */
void stepUp() {
    requestDirectionalStep("up")
}

void stepDown() {
    requestDirectionalStep("down")
}

private void requestDirectionalStep(String direction) {
    if (!(direction in ["up", "down"])) {
        return
    }

    // A still-pending ordinary absolute command takes priority.
    if (state.awaitingPreCommandSync == true) {
        skipDirectionalStep("absolute command pending")
        return
    }

    Long deadline = safeLong(state.movementDeadlineAt)
    Integer activeTarget = safeInteger(state.targetPosition)
    if (activeTarget != null && deadline != null && now() < deadline) {
        skipDirectionalStep("commanded movement is still active")
        return
    }
    if (activeTarget != null && deadline != null && now() >= deadline) {
        movementWatchdog()
        skipDirectionalStep("previous movement is timing out; retry after it settles")
        return
    }
    if (activeTarget != null && deadline == null) {
        // Old driver state must not make a button press issue Stop.
        clearMovementTracking(false)
    }

    // A step performs its own reads; don't mix in obsolete movement reads.
    cancelMovementRefreshes()
    cancelDirectionalStep(null)
    state.stepDirection = direction
    state.stepPhase = "first"
    state.stepFirstPosition = null
    sendEvent(name: "stepStatus", value: "checking ${direction}")
    debugLog("Directional step ${direction}: requesting first motor position")
    refreshPosition()
    runIn(3, "stepVerificationTimeout", [overwrite: true])
}

private void handleDirectionalStepReply(Integer position, String zclCommand) {
    // Only an actual Read Attributes Response participates in step checks.
    if (zclCommand != "01") {
        return
    }

    String direction = state.stepDirection?.toString()
    if (!(direction in ["up", "down"])) {
        return
    }

    if (state.stepPhase == "first") {
        state.stepFirstPosition = position
        state.stepPhase = "waitingSecond"
        unschedule("stepVerificationTimeout")
        debugLog("Directional step ${direction}: first E1 read=${position}%; verifying")
        runInMillis(600, "stepVerificationRead", [overwrite: true])
        return
    }

    if (state.stepPhase != "second") {
        return
    }

    Integer first = safeInteger(state.stepFirstPosition)
    if (first == null || Math.abs(position - first) > 1) {
        skipDirectionalStep("conflicting motor reads: ${first}% then ${position}%")
        return
    }

    // Evaluate against the LATEST motor read, not the initial report, old
    // Hubitat position, requested target or a normalized display value.
    Integer target = nextDirectionalStep(position, direction)
    if (target == null) {
        skipDirectionalStep("already at ${direction == 'up' ? 'upper' : 'lower'} limit")
        return
    }
    if ((direction == "up" && target <= position) ||
        (direction == "down" && target >= position)) {
        skipDirectionalStep("unsafe ${direction} target ${target}% from ${position}%")
        return
    }

    cancelDirectionalStep(null)
    // The second reading is the basis for the actual command. No other
    // driver callback can interleave here (singleThreaded driver).
    debugLog("Directional step ${direction}: verified ${first}%/${position}% -> ${target}%")
    executePositionCommand(target, direction)
    sendEvent(name: "stepStatus", value: "sent ${direction}: ${position}% -> ${target}%")
}

void stepVerificationRead() {
    if (state.stepPhase != "waitingSecond" ||
        !(state.stepDirection in ["up", "down"])) {
        return
    }
    state.stepPhase = "second"
    debugLog("Directional step ${state.stepDirection}: second independent motor read")
    refreshPosition()
    runIn(3, "stepVerificationTimeout", [overwrite: true])
}

void stepVerificationTimeout() {
    if (state.stepDirection in ["up", "down"]) {
        skipDirectionalStep("motor did not reply to ${state.stepPhase} position read")
    }
}

private Integer nextDirectionalStep(Integer rawPosition, String direction) {
    List<Integer> stops = [0, 30, 60, 90, 100]
    Integer basis = rawPosition

    // The E1 may settle at 59/61 when 60 was commanded. Snap this small
    // motor rounding before calculating the NEXT step so Down from 61 -> 30
    // and Up from 61 -> 90, not 60/90.
    for (Integer stopValue : stops) {
        if (Math.abs(basis - stopValue) <= 1) {
            basis = stopValue
            break
        }
    }

    if (direction == "up") {
        return stops.find { Integer s -> s > basis }
    }
    List<Integer> descending = stops.reverse()
    return descending.find { Integer s -> s < basis }
}

private void skipDirectionalStep(String reason) {
    debugLog("Directional step skipped: ${reason}")
    cancelDirectionalStep(null)
    sendEvent(name: "stepStatus", value: "skipped: ${reason}")
}

private void cancelDirectionalStep(String reason) {
    if (reason && state.stepDirection in ["up", "down"]) {
        debugLog("Directional step cancelled: ${reason}")
    }
    state.stepDirection = null
    state.stepPhase = null
    state.stepFirstPosition = null
    unschedule("stepVerificationRead")
    unschedule("stepVerificationTimeout")
}

private void checkDirectionalStepSafety(Integer realMotorPosition) {
    String direction = state.activeStepDirection?.toString()
    Integer target = safeInteger(state.targetPosition)
    if (target == null || !(direction in ["up", "down"])) {
        return
    }
    boolean unsafe =
        (direction == "up" && realMotorPosition > target + 1) ||
        (direction == "down" && realMotorPosition < target - 1)
    if (unsafe) {
        log.warn "${device.displayName}: Unsafe ${direction} step to ${target}% contradicted by E1 ${realMotorPosition}%; stopping"
        stop()
        sendEvent(name: "stepStatus", value: "stopped: ${realMotorPosition}% contradicts ${direction} target ${target}%")
    }
}

void setPosition(position) {
    if (position == null) {
        return
    }

    Integer target = clamp(position as Integer, 0, 100)
    cancelDirectionalStep("superseded by absolute setPosition(${target})")
    debugLog("setPosition(${target})")

    /*
     * The E1 does not volunteer a useful position update when its physical
     * buttons are used. When enabled, ask for the real position first.
     *
     * A returned position report triggers executePendingPosition()
     * immediately. The 1.5 second schedule is only a fallback so a missed
     * response can never prevent the requested Hubitat command.
     */
    if (preCommandPositionSync != false) {
        state.pendingTargetPosition = target
        state.awaitingPreCommandSync = true

        debugLog("Pre-command position sync for target ${target}%")
        refreshPosition()

        /*
         * Normal path: the position response will execute the pending command
         * immediately from parse(). This timer is only a safety fallback.
         */
        runInMillis(
            1500,
            "preCommandSyncFallback",
            [overwrite: true]
        )
        return
    }

    executePositionCommand(target)
}

void preCommandSyncFallback() {
    Integer target = safeInteger(state.pendingTargetPosition)

    if (target == null || state.awaitingPreCommandSync != true) {
        return
    }

    debugLog("Pre-command position sync timed out; sending target ${target}% anyway")
    executePendingPosition()
}

private void executePendingPosition() {
    Integer target = safeInteger(state.pendingTargetPosition)
    if (target == null) {
        return
    }

    /*
     * Clear/cancel everything BEFORE sending the Zigbee write. This prevents
     * the read-response path and fallback path from both executing the same
     * pending command if they occur almost simultaneously.
     */
    state.pendingTargetPosition = null
    state.awaitingPreCommandSync = false
    unschedule("preCommandSyncFallback")

    executePositionCommand(target)
}

private void executePositionCommand(Integer requestedTarget, String directionalIntent = null) {
    Integer target = clamp(requestedTarget, 0, 100)
    Integer current = safeInteger(device.currentValue("position"))
    Integer previousTarget = safeInteger(state.targetPosition)
    String currentShadeState = device.currentValue("windowShade")?.toString()

    state.targetPosition = target
    state.lastCommandedTarget = target
    state.activeStepDirection = directionalIntent

    /*
     * Never suppress a target command just because Hubitat's cached position
     * equals that target. The E1 may already be moving in the other direction.
     */
    if (current != null && target > current) {
        state.commandDirection = "opening"
    } else if (current != null && target < current) {
        state.commandDirection = "closing"
    } else if (previousTarget != null && target != previousTarget) {
        state.commandDirection = target > previousTarget ? "opening" : "closing"
    } else if (currentShadeState in ["opening", "closing"]) {
        if (target >= 100) {
            state.commandDirection = "opening"
        } else if (target <= 0) {
            state.commandDirection = "closing"
        } else {
            state.commandDirection = null
        }
    } else {
        state.commandDirection = null
    }

    /*
     * A pre-command read can briefly return the old endpoint while the motor
     * is already travelling. If direction/target history tells us this is a
     * reversal, consider it running even when that stale read equals target.
     */
    boolean expectedToMove =
        state.commandDirection in ["opening", "closing"] ||
        current == null ||
        Math.abs(target - current) > 1

    if (state.commandDirection in ["opening", "closing"]) {
        sendEvent(name: "windowShade", value: state.commandDirection)
    }

    sendEvent(name: "running", value: expectedToMove ? "true" : "false")

    Float aqaraPosition = hubitatToAqaraPosition(target)
    Integer floatBits = Float.floatToIntBits(aqaraPosition)

    debugLog("Sending position Hubitat=${target}% -> Aqara=${aqaraPosition}; current=${current}")

    sendZigbeeCommands(
        zigbee.writeAttribute(
            0x000D,
            0x0055,
            0x39,
            floatBits
        )
    )

    scheduleMovementRefreshes()
    startMovementWatchdog()
}


private void sendRollerControl(Integer commandValue) {
    debugLog("Roller control value=${commandValue}")

    sendZigbeeCommands(
        zigbee.writeAttribute(
            0x0013,
            0x0055,
            0x21,
            commandValue
        )
    )
}

/*
 * Never retain running=true indefinitely. A commanded move has 25 seconds
 * to report completion; then obtain a fresh position and finally clear the
 * movement flag even if the E1 does not answer.
 */
private void startMovementWatchdog() {
    unschedule("movementWatchdog")
    unschedule("movementWatchdogFinalize")
    state.movementStartedAt = now()
    state.movementDeadlineAt = now() + 25000L
    state.watchdogStartedAt = null
    runIn(25, "movementWatchdog", [overwrite: true])
}

void movementWatchdog() {
    Integer target = safeInteger(state.targetPosition)
    Long deadline = safeLong(state.movementDeadlineAt)
    if (target == null || deadline == null) {
        return
    }
    if (now() < deadline) {
        Integer seconds = Math.max(1, Math.ceil((deadline - now()) / 1000.0) as Integer)
        runIn(seconds, "movementWatchdog", [overwrite: true])
        return
    }
    Long thisMoveStarted = safeLong(state.movementStartedAt)
    if (thisMoveStarted != null &&
        safeLong(state.watchdogStartedAt) == thisMoveStarted) {
        // The final timeout is already scheduled; repeated button presses
        // must never postpone the bounded reset.
        return
    }
    state.watchdogStartedAt = thisMoveStarted
    log.warn "${device.displayName}: Movement to ${target}% timed out; checking position then clearing running"
    refreshPosition()
    runIn(3, "movementWatchdogFinalize", [overwrite: true])
}

void movementWatchdogFinalize() {
    Long startedAt = safeLong(state.movementStartedAt)
    Long checkedStart = safeLong(state.watchdogStartedAt)
    if (startedAt == null || checkedStart == null || startedAt != checkedStart ||
        safeInteger(state.targetPosition) == null) {
        return
    }
    Integer lastMotorPosition = safeInteger(state.lastConfirmedPosition)
    Long lastMotorAt = safeLong(state.lastConfirmedAtMs)
    boolean recentlyRead = lastMotorAt != null && now() - lastMotorAt < 5000L

    log.warn "${device.displayName}: Movement deadline reached; clearing stale running state"
    clearMovementTracking(false)
    cancelMovementRefreshes()
    if (recentlyRead && lastMotorPosition != null) {
        setSettledShadeState(lastMotorPosition)
    } else {
        sendEvent(name: "windowShade", value: "unknown")
    }
}

private void clearMovementTracking(boolean preserveLastCommandedTarget) {
    state.targetPosition = null
    state.commandDirection = null
    state.activeStepDirection = null
    state.movementStartedAt = null
    state.movementDeadlineAt = null
    state.watchdogStartedAt = null
    if (!preserveLastCommandedTarget) {
        state.lastCommandedTarget = null
    }
    unschedule("movementWatchdog")
    unschedule("movementWatchdogFinalize")
    sendEvent(name: "running", value: "false")
}

private void recoverLegacyMovementState() {
    if (safeInteger(state.targetPosition) != null &&
        safeLong(state.movementDeadlineAt) == null) {
        debugLog("Resetting legacy movement target without watchdog")
        clearMovementTracking(false)
    } else if (safeInteger(state.targetPosition) == null &&
               device.currentValue("running")?.toString() == "true") {
        // v0.3.3 could leave this state true after a manual position update.
        sendEvent(name: "running", value: "false")
    }
    cancelDirectionalStep(null)
}

private void cancelMovementRefreshes() {
    unschedule("movementRefresh1")
    unschedule("movementRefresh3")
    unschedule("movementRefresh6")
    unschedule("movementRefresh10")
}

private void scheduleMovementRefreshes() {
    /*
     * A new movement command supersedes any reconciliation reads that were
     * scheduled for an earlier command.
     */
    cancelMovementRefreshes()

    /*
     * These reads are only scheduled after a movement command.
     *
     * Use separate handler names. Multiple runIn() calls for the same handler
     * can overwrite one another, which previously meant the position could
     * remain stale for several seconds.
     */
    runIn(1, "movementRefresh1")
    runIn(3, "movementRefresh3")
    runIn(6, "movementRefresh6")
    runIn(10, "movementRefresh10")
}

void movementRefresh1() {
    refreshPosition()
}

void movementRefresh3() {
    refreshPosition()
}

void movementRefresh6() {
    refreshPosition()
}

void movementRefresh10() {
    refreshPosition()
}


/* -------------------------------------------------------------------------- */
/* E1-specific controls                                                        */
/* -------------------------------------------------------------------------- */

void setMotorSpeed(String speed) {
    Map speeds = [
        "low"   : 0,
        "medium": 1,
        "high"  : 2
    ]

    String requested = speed?.toLowerCase()
    if (!speeds.containsKey(requested)) {
        log.warn "${device.displayName}: Invalid motor speed '${speed}'"
        return
    }

    Integer value = speeds[requested]
    infoLog("Setting motor speed to ${requested}")

    sendZigbeeCommands(
        zigbee.writeAttribute(
            0xFCC0,
            0x0408,
            0x20,
            value,
            [mfgCode: "0x115F"]
        )
    )

    runIn(1, "refreshMotorSpeed")
}

void setReverseDirection(String direction) {
    String requested = direction?.toLowerCase()
    if (!(requested in ["normal", "reversed"])) {
        log.warn "${device.displayName}: Invalid direction '${direction}'"
        return
    }

    Integer value = requested == "reversed" ? 1 : 0
    infoLog("Setting direction to ${requested}")

    sendZigbeeCommands(
        zigbee.writeAttribute(
            0xFCC0,
            0x0400,
            0x10,
            value,
            [mfgCode: "0x115F"]
        )
    )

    runIn(1, "refreshDirection")
}


private void schedulePeriodicPositionPolling() {
    unschedule("periodicPositionPoll")

    Integer minutes = safeInteger(periodicPositionPolling)
    if (minutes == null || minutes <= 0) {
        debugLog("Periodic position polling disabled")
        return
    }

    debugLog("Periodic position polling scheduled every ${minutes} minute(s)")
    runIn(minutes * 60, "periodicPositionPoll", [overwrite: true])
}

void periodicPositionPoll() {
    Integer minutes = safeInteger(periodicPositionPolling)
    if (minutes == null || minutes <= 0) {
        return
    }

    if (state.stepDirection in ["up", "down"]) {
        debugLog("Periodic position poll skipped during directional verification")
    } else {
        debugLog("Periodic position poll")
        refreshPosition()
    }

    runIn(minutes * 60, "periodicPositionPoll", [overwrite: true])
}


/* -------------------------------------------------------------------------- */
/* Refresh                                                                     */
/* -------------------------------------------------------------------------- */

void refresh() {
    debugLog("refresh()")
    refreshPosition()
    refreshBattery()
}

void refreshPosition() {
    debugLog("Reading position")

    sendZigbeeCommands(
        zigbee.readAttribute(
            0x000D,
            0x0055
        )
    )
}

void refreshBattery() {
    debugLog("Reading Aqara battery percentage (FCC0/040A)")

    /*
     * Roller Shade Driver E1 exposes battery percentage directly as:
     *
     *   cluster   0xFCC0
     *   attribute 0x040A
     *   manufacturer code 0x115F
     *
     * The returned value is already an ordinary 0..100 percentage.
     */
    sendZigbeeCommands(
        zigbee.readAttribute(
            0xFCC0,
            0x040A,
            [mfgCode: "0x115F"]
        )
    )
}

void refreshDirection() {
    debugLog("Reading direction")
    sendZigbeeCommands(
        zigbee.readAttribute(0xFCC0, 0x0400, [mfgCode: "0x115F"])
    )
}

void refreshMotorSpeed() {
    debugLog("Reading motor speed")
    sendZigbeeCommands(
        zigbee.readAttribute(0xFCC0, 0x0408, [mfgCode: "0x115F"])
    )
}

void refreshAdvanced() {
    debugLog("refreshAdvanced()")

    List<String> cmds = []

    // Normal status
    cmds += zigbee.readAttribute(0x000D, 0x0055)
    cmds += zigbee.readAttribute(0xFCC0, 0x040A, [mfgCode: "0x115F"])

    // E1 advanced status
    cmds += zigbee.readAttribute(0xFCC0, 0x0400, [mfgCode: "0x115F"])
    cmds += zigbee.readAttribute(0xFCC0, 0x0402, [mfgCode: "0x115F"])
    cmds += zigbee.readAttribute(0xFCC0, 0x0408, [mfgCode: "0x115F"])
    cmds += zigbee.readAttribute(0xFCC0, 0x0409, [mfgCode: "0x115F"])

    sendZigbeeCommands(cmds)
}


/* -------------------------------------------------------------------------- */
/* Zigbee parsing                                                              */
/* -------------------------------------------------------------------------- */

def parse(String description) {
    debugLog("RX: ${description}")

    /*
     * The E1 emits normal ZDO/profile-0000 traffic while awake/rejoining.
     * It does not contain shade position, but it is a useful low-cost hint
     * that the battery device is active. Use any such traffic as an
     * opportunity to read the proven 000D/0055 position, throttled so unusual
     * network chatter cannot create a burst of reads.
     */
    if (description?.startsWith("catchall: 0000 ")) {
        markCheckin()

        List<String> parts = description.tokenize(" ")
        String zdoCluster = parts.size() > 2 ? parts[2] : "unknown"
        debugLog("ZDO activity cluster ${zdoCluster}")

        if (syncPositionOnHeartbeat != false &&
            !(state.stepDirection in ["up", "down"])) {
            Long nowMs = now()
            Long lastSync = state.lastHeartbeatPositionSync instanceof Number ?
                (state.lastHeartbeatPositionSync as Long) : 0L
            Long lastPositionEvent = state.lastPositionEventAt instanceof Number ?
                (state.lastPositionEventAt as Long) : 0L

            Long freshestPositionActivity = Math.max(lastSync, lastPositionEvent)

            /*
             * Natural E1 ZDO activity has been observed roughly every
             * 50-75 seconds. A 30-second guard prevents bursts while allowing
             * every normal heartbeat to repair stale state after local-button
             * operation.
             */
            if ((nowMs - freshestPositionActivity) >= 30000L) {
                state.lastHeartbeatPositionSync = nowMs
                debugLog("Device-activity position sync")
                refreshPosition()
            } else {
                debugLog("Device-activity position sync skipped; position was refreshed recently")
            }
        }
        return
    }

    Map msg
    try {
        msg = zigbee.parseDescriptionAsMap(description)
    } catch (Exception e) {
        log.warn "${device.displayName}: Unable to parse Zigbee message: ${e.message}"
        return
    }

    if (!msg) {
        return
    }

    markCheckin()

    String profile = normalizeHex(msg.profileId)
    String cluster = normalizeHex(msg.cluster ?: msg.clusterId)
    String attr = normalizeHex(msg.attrId)
    String command = normalizeHex(msg.command)

    if (profile == "0000") {
        debugLog("Ignoring ZDO message")
        return
    }

    /*
     * Write Attributes Response.
     * command 0x04 with data[0] == 0x00 means success.
     */
    if (command == "04" && msg.data instanceof List && msg.data.size() > 0) {
        String status = normalizeHex(msg.data[0])
        if (status == "00") {
            debugLog("Write Attributes Response: SUCCESS")
        } else {
            log.warn "${device.displayName}: Write Attributes Response status=0x${status}"
        }
        return
    }

    /*
     * Default Response.
     */
    if (command == "0B") {
        debugLog("Default Response: ${msg.data}")
        return
    }

    /*
     * Analog Output Present Value = actual E1 position.
     */
    if (cluster == "000D" && attr == "0055" && msg.value != null) {
        Float aqaraPosition = decodeFloat(msg.value.toString())

        if (aqaraPosition != null && !Float.isNaN(aqaraPosition) &&
            !Float.isInfinite(aqaraPosition) &&
            aqaraPosition >= 0.0f && aqaraPosition <= 100.0f) {

            Integer hubitatPosition = aqaraToHubitatPosition(aqaraPosition)
            debugLog("Motor position raw=${aqaraPosition}, Hubitat=${hubitatPosition}% (invertPosition=${invertPosition == true})")

            // If a post-command reply proves that a directional step would
            // move the wrong way, stop it rather than continue a bad target.
            checkDirectionalStepSafety(hubitatPosition)
            positionEvent(hubitatPosition)
            handleDirectionalStepReply(hubitatPosition, command)

            /*
             * This position may be the answer to the pre-command synchronization
             * read. Execute the pending movement promptly rather than waiting
             * for the fallback timer.
             */
            if (state.awaitingPreCommandSync == true &&
                safeInteger(state.pendingTargetPosition) != null) {

                debugLog("Pre-command position sync complete")
                executePendingPosition()
            }
        } else {
            log.warn "${device.displayName}: Rejecting invalid motor position ${msg.value} (decoded=${aqaraPosition})"
        }
        return
    }

    /*
     * The E1 can emit Window Covering 0102/0008 reports, but testing showed
     * they may be stale and disagree with the proven Analog Output 000D/0055
     * position. Log them for diagnostics only; never overwrite Hubitat state.
     */
    if (cluster == "0102" && attr == "0008" && msg.value != null) {
        debugLog("Ignoring non-authoritative 0102/0008 position value=${msg.value}")
        return
    }

    /*
     * Standard battery percentage remaining is reported in half-percent units.
     */
    if (cluster == "0001" && attr == "0021" && msg.value != null) {
        try {
            Integer raw = Integer.parseInt(msg.value.toString(), 16)
            Integer battery = clamp(Math.round(raw / 2.0) as Integer, 0, 100)

            debugLog("Battery=${battery}%")
            sendEvent(name: "battery", value: battery, unit: "%")
        } catch (Exception e) {
            log.warn "${device.displayName}: Could not decode battery ${msg.value}"
        }
        return
    }

    /*
     * E1 manufacturer cluster.
     */
    if (cluster == "FCC0") {
        parseE1ManufacturerAttribute(attr, msg)
        return
    }

    /*
     * Multistate Output can report its Present Value as well.
     * It is primarily used for movement commands, so we log it for diagnostics.
     */
    if (cluster == "0013" && attr == "0055") {
        debugLog("Multistate Output Present Value=${msg.value}")
        return
    }

    debugLog("Unhandled Zigbee message: ${msg}")
}

private void parseE1ManufacturerAttribute(String attr, Map msg) {
    if (msg.value == null) {
        debugLog("FCC0 attr ${attr} with no value")
        return
    }

    Integer value = parseHexInt(msg.value)

    switch (attr) {
        case "0400":
            if (value != null) {
                String direction = value != 0 ? "reversed" : "normal"
                debugLog("Direction=${direction}")
                sendEvent(name: "reverseDirection", value: direction)
            }
            break

        case "0402":
            if (value != null) {
                String calibrated = value != 0 ? "true" : "false"
                debugLog("Calibrated=${calibrated}")
                sendEvent(name: "calibrated", value: calibrated)
            }
            break

        case "0408":
            if (value != null) {
                Map speedNames = [0: "low", 1: "medium", 2: "high"]
                String speed = speedNames.containsKey(value) ? speedNames[value] : "unknown"
                debugLog("Motor speed=${speed}")
                sendEvent(name: "motorSpeed", value: speed)
            }
            break

        case "0409":
            if (value != null) {
                String chargingState
                if (value == 1) {
                    chargingState = "charging"
                } else if (value == 2) {
                    chargingState = "not charging"
                } else {
                    chargingState = "unknown"
                }

                debugLog("Charging=${chargingState}")
                sendEvent(name: "charging", value: chargingState)
            }
            break

        case "040A":
            if (value != null) {
                Integer battery = clamp(value, 0, 100)
                debugLog("Battery=${battery}% (FCC0/040A)")
                sendEvent(name: "battery", value: battery, unit: "%")
            }
            break

        case "00F7":
            /*
             * Some Aqara firmware may send this packed diagnostic structure
             * unsolicited. Keep support for it, but do not poll it because
             * this E1 firmware returns UNSUPPORTED_ATTRIBUTE to a direct read.
             */
            parseAqaraE1DiagnosticBlob(msg.value.toString())
            break

        default:
            debugLog("Unhandled FCC0 attribute 0x${attr}: ${msg.value}")
            break
    }
}


/* -------------------------------------------------------------------------- */
/* State handling                                                              */
/* -------------------------------------------------------------------------- */

void positionEvent(Integer position) {
    Integer rawPosition = position // parser already rejected invalid motor values

    // This is the E1's ACTUAL decoded reply, not target/assumed/normalized
    // position. A valid reply may still be stale or in flight; directional
    // steps therefore require two consistent reads before movement.
    Long receivedAt = now()
    state.lastConfirmedPosition = rawPosition
    state.lastConfirmedAtMs = receivedAt
    sendEvent(name: "confirmedPosition", value: rawPosition, unit: "%")
    sendEvent(
        name: "confirmedPositionAt",
        value: new Date(receivedAt).format("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", TimeZone.getTimeZone("UTC"))
    )

    Integer target = safeInteger(state.targetPosition)
    Integer lastCommandedTarget = safeInteger(state.lastCommandedTarget)

    /*
     * The E1 can settle one percentage point either side of the requested
     * value. Example from real hardware: Hubitat target 60%, E1 reports 61%.
     *
     * Treat +/-1% as the commanded endpoint. Keep the remembered target after
     * the move finishes so later heartbeat/refresh reads do not change 60 back
     * to 61. As soon as the device genuinely moves more than 1% away (for
     * example by a physical-button operation), stop applying the normalization.
     */
    Integer reportedPosition = rawPosition

    if (target != null && Math.abs(rawPosition - target) <= 1) {
        reportedPosition = target

        if (rawPosition != target) {
            debugLog(
                "Position ${rawPosition}% is within 1% of target ${target}%; " +
                "reporting ${target}% to Hubitat"
            )
        }
    } else if (target == null &&
               lastCommandedTarget != null &&
               Math.abs(rawPosition - lastCommandedTarget) <= 1) {

        reportedPosition = lastCommandedTarget

        if (rawPosition != lastCommandedTarget) {
            debugLog(
                "Position ${rawPosition}% is within 1% of last commanded " +
                "target ${lastCommandedTarget}%; reporting " +
                "${lastCommandedTarget}% to Hubitat"
            )
        }
    } else if (target == null &&
               lastCommandedTarget != null &&
               Math.abs(rawPosition - lastCommandedTarget) > 1) {

        // A real/manual move has occurred; the device value is authoritative.
        state.lastCommandedTarget = null
    }

    state.lastPositionEventAt = now()

    sendEvent(name: "position", value: reportedPosition, unit: "%")
    sendEvent(name: "level", value: reportedPosition, unit: "%")

    // A separate confirmation event for every valid E1 position reply,
    // including when its normalized percentage has not changed.
    // Emit only after the normal position and level attributes are updated.
    sendEvent(name: "positionReport", value: reportedPosition, unit: "%", isStateChange: true)

    /*
     * Preserve a useful moving state while a Hubitat command is in progress.
     */
    if (target != null) {
        if (Math.abs(rawPosition - target) <= 1) {
            clearMovementTracking(true)
            setSettledShadeState(reportedPosition)
        } else if (state.commandDirection in ["opening", "closing"]) {
            sendEvent(name: "running", value: "true")
            sendEvent(name: "windowShade", value: state.commandDirection)
        }
    } else {
        // A changed position alone does not prove the motor is STILL moving.
        // Local physical-button changes may only be seen long after stopping.
        setSettledShadeState(reportedPosition)
    }

    /*
     * If reports stop, settle the shade state shortly afterwards.
     */
    runIn(2, "settleShadeState")

    /*
     * Switch follows whether the blind is completely closed.
     */
    sendEvent(name: "switch", value: reportedPosition <= 0 ? "off" : "on")
}

void settleShadeState() {
    Integer position = safeInteger(device.currentValue("position"))
    if (position == null) {
        return
    }

    Integer target = safeInteger(state.targetPosition)

    if (target != null) {
        if (Math.abs(position - target) <= 1) {
            clearMovementTracking(true)
        } else {
            Long deadline = safeLong(state.movementDeadlineAt)
            if (deadline != null && now() < deadline) {
                // Only keep moving before the bounded watchdog deadline.
                if (state.commandDirection in ["opening", "closing"]) {
                    sendEvent(name: "windowShade", value: state.commandDirection)
                }
                return
            }
            movementWatchdog()
            return
        }
    }

    setSettledShadeState(position)
}

private void setSettledShadeState(Integer position) {
    sendEvent(name: "running", value: "false")

    String shadeState

    if (position <= 0) {
        shadeState = "closed"
    } else if (position >= 100) {
        shadeState = "open"
    } else {
        shadeState = "partially open"
    }

    sendEvent(name: "windowShade", value: shadeState)
}


/* -------------------------------------------------------------------------- */
/* Helpers                                                                     */
/* -------------------------------------------------------------------------- */

private void parseAqaraE1DiagnosticBlob(String hexValue) {
    if (!hexValue) {
        return
    }

    Map<Integer, Object> values = parseAqaraTlv(hexValue)
    debugLog("Aqara 00F7 parsed=${values}")

    /*
     * If an unsolicited 00F7 diagnostic blob is received, tag 0x65
     * (decimal 101) can also carry battery percentage. Normal active battery
     * polling for this device uses FCC0/040A instead.
     */
    if (values.containsKey(0x65)) {
        Integer battery = safeInteger(values[0x65])

        if (battery != null) {
            battery = clamp(battery, 0, 100)
            debugLog("Battery=${battery}% (Aqara 00F7 tag 0x65)")
            sendEvent(name: "battery", value: battery, unit: "%")
        }
    } else {
        debugLog("Aqara 00F7 did not contain battery tag 0x65")
    }

}

/*
 * Parse the compact Aqara TLV structure used inside FCC0/00F7.
 *
 * Each item is:
 *     tag (1 byte), Zigbee datatype (1 byte), value (datatype-sized)
 *
 * Xiaomi/Aqara numeric values use Zigbee little-endian byte ordering.
 * Only normal scalar/string types are needed here; unknown types are
 * logged and parsing stops rather than risking a false battery value.
 */
private Map<Integer, Object> parseAqaraTlv(String hexValue) {
    Map<Integer, Object> result = [:]

    String hex = hexValue.replaceAll("[^0-9A-Fa-f]", "")
    if ((hex.length() % 2) != 0) {
        log.warn "${device.displayName}: Odd-length Aqara 00F7 value: ${hexValue}"
        return result
    }

    List<Integer> bytes = []
    for (Integer i = 0; i < hex.length(); i += 2) {
        bytes << Integer.parseInt(hex.substring(i, i + 2), 16)
    }

    Integer pos = 0

    while (pos + 1 < bytes.size()) {
        Integer tag = bytes[pos++]
        Integer type = bytes[pos++]

        Map decoded = decodeAqaraTlvValue(bytes, pos, type)

        if (decoded == null) {
            debugLog("Stopping 00F7 parse at tag=0x${Integer.toHexString(tag)}, type=0x${Integer.toHexString(type)}")
            break
        }

        result[tag] = decoded.value
        pos = decoded.nextPos as Integer
    }

    return result
}

private Map decodeAqaraTlvValue(List<Integer> bytes, Integer pos, Integer type) {
    Integer length
    boolean signed = false
    boolean floating = false

    switch (type) {
        case 0x10: // bool
        case 0x18: // bitmap8
        case 0x20: // uint8
        case 0x30: // enum8
            length = 1
            break

        case 0x19: // bitmap16
        case 0x21: // uint16
        case 0x31: // enum16
            length = 2
            break

        case 0x1A: // bitmap24
        case 0x22: // uint24
            length = 3
            break

        case 0x1B: // bitmap32
        case 0x23: // uint32
            length = 4
            break

        case 0x28: // int8
            length = 1
            signed = true
            break

        case 0x29: // int16
            length = 2
            signed = true
            break

        case 0x2A: // int24
            length = 3
            signed = true
            break

        case 0x2B: // int32
            length = 4
            signed = true
            break

        case 0x39: // single precision float
            length = 4
            floating = true
            break

        case 0x41: // octet string
        case 0x42: // character string
            if (pos >= bytes.size()) {
                return null
            }
            Integer strLength = bytes[pos++]
            if (pos + strLength > bytes.size()) {
                return null
            }
            List<Integer> strBytes = bytes.subList(pos, pos + strLength)
            Object value
            if (type == 0x42) {
                value = strBytes.collect { (char)(it as Integer) }.join()
            } else {
                value = strBytes.collect { String.format("%02X", it) }.join()
            }
            return [value: value, nextPos: pos + strLength]

        default:
            return null
    }

    if (pos + length > bytes.size()) {
        return null
    }

    List<Integer> raw = bytes.subList(pos, pos + length)

    if (floating) {
        Integer bits = 0
        for (Integer i = 0; i < 4; i++) {
            bits |= (raw[i] & 0xFF) << (8 * i)
        }
        return [value: Float.intBitsToFloat(bits), nextPos: pos + length]
    }

    Long value = 0
    for (Integer i = 0; i < length; i++) {
        value |= ((raw[i] & 0xFFL) << (8 * i))
    }

    if (signed) {
        Integer bitCount = length * 8
        Long signBit = 1L << (bitCount - 1)
        if ((value & signBit) != 0) {
            value -= (1L << bitCount)
        }
    }

    return [value: value, nextPos: pos + length]
}

private Float hubitatToAqaraPosition(Integer hubitatPosition) {
    Integer position = clamp(hubitatPosition, 0, 100)
    return (invertPosition == true ? 100 - position : position) as Float
}

private Integer aqaraToHubitatPosition(Float aqaraPosition) {
    Integer rawPosition = clamp(Math.round(aqaraPosition) as Integer, 0, 100)
    return invertPosition == true ? 100 - rawPosition : rawPosition
}

private void restoreCorrectModel() {
    if (getDeviceDataByName("model") != "lumi.curtain.acn002") {
        updateDataValue("model", "lumi.curtain.acn002")
        infoLog("Restored model to lumi.curtain.acn002")
    }
}

private void markCheckin() {
    String stamp = new Date().format("yyyy-MM-dd HH:mm:ss")
    sendEvent(name: "lastCheckin", value: stamp, isStateChange: true)
}

private Float decodeFloat(String hexValue) {
    try {
        Long rawBits = Long.parseLong(hexValue, 16)
        return Float.intBitsToFloat(rawBits.intValue())
    } catch (Exception ignored) {
        return null
    }
}

private Integer parseHexInt(Object value) {
    try {
        return Integer.parseInt(value.toString(), 16)
    } catch (Exception ignored) {
        return null
    }
}

private Integer safeInteger(Object value) {
    if (value == null) {
        return null
    }

    try {
        return value as Integer
    } catch (Exception ignored) {
        return null
    }
}

private Long safeLong(Object value) {
    if (value == null) {
        return null
    }
    try {
        return value as Long
    } catch (Exception ignored) {
        return null
    }
}

private Integer clamp(Integer value, Integer minValue, Integer maxValue) {
    return Math.max(minValue, Math.min(maxValue, value))
}

private String normalizeHex(Object value) {
    if (value == null) {
        return ""
    }

    String text = value.toString().toUpperCase()

    if (text.startsWith("0X")) {
        text = text.substring(2)
    }

    return text.padLeft(2, "0")
}

private void sendZigbeeCommands(List<String> commands) {
    if (!commands) {
        return
    }

    debugLog("TX: ${commands}")

    hubitat.device.HubMultiAction actions = new hubitat.device.HubMultiAction()

    commands.each { String command ->
        actions.add(
            new hubitat.device.HubAction(
                command,
                hubitat.device.Protocol.ZIGBEE
            )
        )
    }

    sendHubCommand(actions)
}

void logsOff() {
    if (debugLogging) {
        log.warn "${device.displayName}: Debug logging disabled automatically"
        device.updateSetting("debugLogging", [value: "false", type: "bool"])
    }
}

private void infoLog(String message) {
    if (infoLogging == null || infoLogging) {
        log.info "${device.displayName}: ${message}"
    }
}

private void debugLog(String message) {
    if (debugLogging) {
        log.debug "${device.displayName}: ${message}"
    }
}
