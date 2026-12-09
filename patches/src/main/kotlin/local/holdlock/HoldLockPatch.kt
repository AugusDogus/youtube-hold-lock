/*
 * The tap and hold, player overlay and haptics anchors are adapted from Morphe's Hold gesture
 * and haptic feedback patches (https://github.com/MorpheApp/morphe-patches), changed to call
 * this patch's extension. See NOTICE.
 */

package local.holdlock

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.checkCast
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.removeInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val EXTENSION = "Llocal/holdlock/HoldLock;"

private var insetOverlayId = -1L
private var previousButtonId = -1L
private var nextButtonId = -1L

private fun resource(id: Long, name: String) =
    if (id >= 0) id else throw PatchException("Hold lock: resource id/$name was not resolved")

/** YouTube's runnable that starts tap and hold at 2x. Same anchor Morphe's Hold gesture uses. */
private object TapAndHoldSpeedFingerprint : Fingerprint(
    name = "run",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf(),
    filters = listOf(
        fieldAccess(opcode = Opcode.IGET_OBJECT, type = "Landroid/os/Handler;"),
        methodCall(opcode = Opcode.INVOKE_VIRTUAL, smali = "Landroid/os/Handler;->removeCallbacks(Ljava/lang/Runnable;)V"),
        methodCall(opcode = Opcode.INVOKE_VIRTUAL, parameters = listOf(), returnType = "Z"),
        opcode(Opcode.IF_EQZ),
        fieldAccess(opcode = Opcode.IGET_BOOLEAN, type = "Z"),
        // "Already playing faster".
        opcode(Opcode.IF_NEZ),
        opcode(Opcode.IGET_OBJECT),
        literal(2.0f),
    ),
)

/** The class that builds the player layout. */
private object LayoutConstructorFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    filters = listOf(
        literal(159962),
        literal({ resource(previousButtonId, "player_control_previous_button_touch_area") }),
        literal({ resource(nextButtonId, "player_control_next_button_touch_area") }),
        methodCall(parameters = listOf("Landroid/view/View;", "I")),
    ),
)

/** Inflates the player overlay frame that SponsorBlock and Morphe's Hold gesture draw in. */
private object ControlsOverlayFingerprint : Fingerprint(
    classFingerprint = LayoutConstructorFingerprint,
    returnType = "V",
    parameters = listOf(),
    filters = listOf(
        literal({ resource(insetOverlayId, "inset_overlay_view_layout") }),
        checkCast("Landroid/widget/FrameLayout;", MatchAfterWithin(20)),
    ),
)

/**
 * The long press of a Shorts page. With type 1 it plays the Short faster while held
 * ("speedmaster"): a haptic, a log event with id 307700, then the speed change.
 */
private object ShortsLongPressFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("I"),
    filters = listOf(
        methodCall(opcode = Opcode.INVOKE_VIRTUAL, name = "performHapticFeedback", parameters = listOf("I"), returnType = "Z"),
        opcode(Opcode.IGET_OBJECT, MatchAfterImmediately()),
        literal(307700, location = MatchAfterWithin(8)),
    ),
)

/** Keeps the vibrator YouTube buzzes with when tap and hold starts. */
private object TapAndHoldHapticsHandlerFingerprint : Fingerprint(
    name = "<init>",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.CONSTRUCTOR),
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Landroid/os/Handler;"),
    filters = listOf(
        string("vibrator"),
        checkCast("Landroid/os/Vibrator;"),
        fieldAccess(opcode = Opcode.IPUT_OBJECT, type = "Ljava/lang/Object;", location = MatchAfterImmediately()),
    ),
)

/** Buzzes for 25ms when tap and hold starts, which would cut off X's long press haptic. */
private object TapAndHoldHapticsFingerprint : Fingerprint(
    name = "run",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf(),
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET_OBJECT,
            reference = { TapAndHoldHapticsHandlerFingerprint.instructionMatches.last().fieldReference },
        ),
        checkCast("Landroid/os/Vibrator;"),
        string("Failed to easy seek haptics vibrate."),
    ),
)

@Suppress("unused")
val holdLockPatch = bytecodePatch(
    name = "Hold lock",
    description = "Tap and hold the player for 2x, then drag down to fill the ring and keep 2x after you let go, like X. " +
        "Disable Morphe's Hold gesture patch when using this.",
) {
    compatibleWith(Compatibility(
        name = "YouTube",
        packageName = "com.google.android.youtube",
        apkFileType = ApkFileType.APK_REQUIRED,
        appIconColor = 0xFF0033,
        signatures = setOf(
            "5aad2bee6db95d17e05a08d7d1e64c10a1511879154483916b6ae6c7fd9cb0c6",
            "3d7a1223019aa39d9ea0e3436ab7c0896bfb4fb679f4de5fe7c23f326c8f994a",
        ),
        targets = listOf("21.47.483", "21.47.484", "21.49.124").map { AppTarget(version = it) },
    ))

    dependsOn(resourcePatch {
        execute {
            insetOverlayId = resourceIds.get(ResourceType.ID, "inset_overlay_view_layout")
            previousButtonId = resourceIds.get(ResourceType.ID, "player_control_previous_button_touch_area")
            nextButtonId = resourceIds.get(ResourceType.ID, "player_control_next_button_touch_area")
        }
    })
    extendWith("extensions/hold-lock.dex")

    execute {
        // Other patches change this method, so match it as it is now.
        TapAndHoldSpeedFingerprint.let {
            it.clearMatch()
            it.method.apply {
                val alreadyFasterIndex = it.instructionMatches[5].index
                val register = getInstruction<OneRegisterInstruction>(alreadyFasterIndex).registerA
                // Leaves out what the app does for tap and hold when the extension takes over.
                addInstructionsWithLabels(
                    alreadyFasterIndex,
                    """
                        if-nez v$register, :original
                        invoke-static { }, $EXTENSION->onTapAndHold()Z
                        move-result v$register
                        if-eqz v$register, :original
                        return-void
                        :original
                        nop
                    """,
                )
            }
        }

        // Only X's haptics while a hold of this patch runs.
        TapAndHoldHapticsFingerprint.let {
            // The same method as the tap and hold runnable, which is changed above.
            it.clearMatch()
            it.method.apply {
                val index = it.instructionMatches.first().index
                val register = getInstruction<TwoRegisterInstruction>(index).registerA
                addInstructions(
                    index + 1,
                    """
                        invoke-static { v$register }, $EXTENSION->tapAndHoldVibrator(Ljava/lang/Object;)Ljava/lang/Object;
                        move-result-object v$register
                    """,
                )
            }
        }

        // Shorts: take over where the faster playback of a held Short starts.
        ShortsLongPressFingerprint.let {
            it.method.apply {
                // The page itself is passed as the ViewGroup to draw in.
                var type: String? = it.classDef.type
                while (type != null && type != "Landroid/widget/FrameLayout;") {
                    type = classDefByOrNull(type)?.superclass
                }
                if (type == null) {
                    throw PatchException("Hold lock: Shorts long press is not in a FrameLayout: ${it.classDef.type}")
                }
                val hapticIndex = it.instructionMatches.first().index
                // Written by the next instruction before anything reads it, so it is free here.
                val free = getInstruction<OneRegisterInstruction>(it.instructionMatches[1].index).registerA
                // Both ways into the faster playback branch to the haptic, so the hook takes its label.
                addInstruction(hapticIndex + 1, getInstruction(hapticIndex))
                addInstructionsWithLabels(
                    hapticIndex + 1,
                    """
                        invoke-static { p0 }, $EXTENSION->onShortsTapAndHold(Landroid/view/ViewGroup;)Z
                        move-result v$free
                        if-eqz v$free, :original
                        return-void
                        :original
                        nop
                    """,
                )
                removeInstruction(hapticIndex)
            }
        }

        ControlsOverlayFingerprint.let {
            it.clearMatch()
            it.method.apply {
                val checkCastIndex = it.instructionMatches.last().index
                val frame = getInstruction<OneRegisterInstruction>(checkCastIndex).registerA
                addInstruction(
                    checkCastIndex + 1,
                    "invoke-static { v$frame }, $EXTENSION->initialize(Landroid/view/ViewGroup;)V",
                )
            }
        }
    }
}
