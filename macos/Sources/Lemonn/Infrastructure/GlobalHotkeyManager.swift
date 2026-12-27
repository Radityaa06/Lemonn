// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Carbon.HIToolbox
import Foundation

enum GlobalHotkeyPreset: String, CaseIterable, Identifiable, Codable {
    case controlSpace = "controlSpace"
    case controlOptionSpace = "controlOptionSpace"
    case commandShiftL = "commandShiftL"
    case controlOptionL = "controlOptionL"
    case optionSpace = "optionSpace"
    case disabled = "disabled"

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .controlSpace: return "⌃ Space (Control + Space)"
        case .controlOptionSpace: return "⌃ ⌥ Space (Control + Option + Space)"
        case .commandShiftL: return "⌘ ⇧ L (Command + Shift + L)"
        case .controlOptionL: return "⌃ ⌥ L (Control + Option + L)"
        case .optionSpace: return "⌥ Space (Option + Space)"
        case .disabled: return "Disabled"
        }
    }

    var shortBadge: String {
        switch self {
        case .controlSpace: return "⌃Space"
        case .controlOptionSpace: return "⌃⌥Space"
        case .commandShiftL: return "⌘⇧L"
        case .controlOptionL: return "⌃⌥L"
        case .optionSpace: return "⌥Space"
        case .disabled: return "Off"
        }
    }

    var keyCode: UInt32 {
        switch self {
        case .controlSpace, .controlOptionSpace, .optionSpace: return UInt32(kVK_Space)
        case .commandShiftL, .controlOptionL: return UInt32(kVK_ANSI_L)
        case .disabled: return 0
        }
    }

    var carbonModifiers: UInt32 {
        switch self {
        case .controlSpace: return UInt32(controlKey)
        case .controlOptionSpace, .controlOptionL: return UInt32(controlKey | optionKey)
        case .commandShiftL: return UInt32(cmdKey | shiftKey)
        case .optionSpace: return UInt32(optionKey)
        case .disabled: return 0
        }
    }
}

/// Zero-permission system-wide hotkey using Carbon RegisterEventHotKey (works from any app, 0% idle CPU).
final class GlobalHotkeyManager {
    static let shared = GlobalHotkeyManager()

    private var hotKeyRef: EventHotKeyRef?
    private var eventHandlerRef: EventHandlerRef?
    private var callback: (() -> Void)?

    private let hotKeySignature: OSType = 0x4C4D4E4E // 'LMNN'
    private let hotKeyID: UInt32 = 1

    private init() {}

    func register(preset: GlobalHotkeyPreset, onTrigger: @escaping () -> Void) {
        unregister()
        self.callback = onTrigger

        guard preset != .disabled else { return }

        if eventHandlerRef == nil {
            var eventSpec = EventTypeSpec(
                eventClass: OSType(kEventClassKeyboard),
                eventKind: UInt32(kEventHotKeyPressed)
            )
            let userData = Unmanaged.passUnretained(self).toOpaque()
            InstallEventHandler(
                GetApplicationEventTarget(),
                { _, eventRef, userData -> OSStatus in
                    guard let userData, let eventRef else { return noErr }
                    var hkID = EventHotKeyID()
                    let status = GetEventParameter(
                        eventRef,
                        EventParamName(kEventParamDirectObject),
                        EventParamType(typeEventHotKeyID),
                        nil,
                        MemoryLayout<EventHotKeyID>.size,
                        nil,
                        &hkID
                    )
                    if status == noErr && hkID.signature == 0x4C4D4E4E && hkID.id == 1 {
                        let manager = Unmanaged<GlobalHotkeyManager>.fromOpaque(userData).takeUnretainedValue()
                        DispatchQueue.main.async {
                            manager.callback?()
                        }
                    }
                    return noErr
                },
                1,
                &eventSpec,
                userData,
                &eventHandlerRef
            )
        }

        let hkID = EventHotKeyID(signature: hotKeySignature, id: hotKeyID)
        let status = RegisterEventHotKey(
            preset.keyCode,
            preset.carbonModifiers,
            hkID,
            GetApplicationEventTarget(),
            0,
            &hotKeyRef
        )
        if status != noErr {
            NSLog("Lemonn: RegisterEventHotKey failed with status %d for %@", status, preset.shortBadge)
        }
    }

    func unregister() {
        if let hotKeyRef {
            UnregisterEventHotKey(hotKeyRef)
            self.hotKeyRef = nil
        }
    }

    deinit {
        unregister()
        if let eventHandlerRef {
            RemoveEventHandler(eventHandlerRef)
        }
    }
}
