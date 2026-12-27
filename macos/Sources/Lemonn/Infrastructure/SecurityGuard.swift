// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import Darwin
import Foundation
import Security

enum SecurityGuard {
    static let expectedBundleID = "org.opensource.Lemonn"
    static let copyrightNotice = "Copyright © 2026 Jyothi Raditya C. All rights reserved."
    static let allowedUpdateHosts: Set<String> = [
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    ]

    /// Verifies that the running .app bundle matches the expected identifier and has an intact code signature.
    static func verifyBundleIntegrity() -> Bool {
        #if DEBUG
        return true
        #else
        guard Bundle.main.bundleURL.pathExtension == "app" else { return true }
        guard Bundle.main.bundleIdentifier == expectedBundleID else { return false }

        var staticCode: SecStaticCode?
        guard SecStaticCodeCreateWithPath(Bundle.main.bundleURL as CFURL, [], &staticCode) == errSecSuccess,
              let code = staticCode else {
            return false
        }
        let flags = SecCSFlags(rawValue: kSecCSCheckAllArchitectures | kSecCSCheckNestedCode | kSecCSStrictValidate)
        return SecStaticCodeCheckValidity(code, flags, nil) == errSecSuccess
        #endif
    }

    /// Rejects non-HTTPS or unexpected-host update download URLs to prevent MITM/hijack redirects.
    static func isTrustedUpdateURL(_ url: URL) -> Bool {
        guard url.scheme?.lowercased() == "https",
              let host = url.host?.lowercased() else {
            return false
        }
        return allowedUpdateHosts.contains(host)
    }

    /// Detects attached debuggers via Darwin sysctl P_TRACED (Release builds only).
    static func isDebuggerAttached() -> Bool {
        #if DEBUG
        return false
        #else
        var info = kinfo_proc()
        var mib: [Int32] = [CTL_KERN, KERN_PROC, KERN_PROC_PID, getpid()]
        var size = MemoryLayout<kinfo_proc>.stride
        let result = sysctl(&mib, UInt32(mib.count), &info, &size, nil, 0)
        guard result == 0 else { return false }
        return (info.kp_proc.p_flag & P_TRACED) != 0
        #endif
    }
}
