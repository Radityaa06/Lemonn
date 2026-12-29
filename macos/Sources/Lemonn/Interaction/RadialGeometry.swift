// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import CoreGraphics
import Foundation

struct RadialGeometry {
    static let outerRadius: CGFloat = 196
    static let innerRadius: CGFloat = 72
    static let wheelCanvasSize: CGFloat = 440
    static let gapDegrees: Double = 3.6
    static let hitMarginOuter: CGFloat = 30
    static let minWheelScale: CGFloat = 0.70
    static let maxWheelScale: CGFloat = 1.30
    static let defaultWheelScale: CGFloat = 1.0

    static func clampedScale(_ scale: CGFloat) -> CGFloat {
        guard scale.isFinite else { return defaultWheelScale }
        return min(maxWheelScale, max(minWheelScale, scale))
    }

    static func canvasSize(forScale scale: CGFloat) -> CGFloat {
        round(wheelCanvasSize * clampedScale(scale))
    }

    static func outerRadius(forScale scale: CGFloat) -> CGFloat {
        round(outerRadius * clampedScale(scale))
    }

    static func innerRadius(forScale scale: CGFloat) -> CGFloat {
        round(innerRadius * clampedScale(scale))
    }

    static func hitMarginOuter(forScale scale: CGFloat) -> CGFloat {
        round(hitMarginOuter * clampedScale(scale))
    }

    /// Maps a point in top-left SwiftUI / flipped-AppKit coordinates to a wedge index `[0, count-1]`,
    /// returning `nil` inside the inner dead zone (`< innerRadius`) or outside the wheel.
    static func segmentIndex(
        for point: CGPoint,
        center: CGPoint,
        count: Int,
        scale: CGFloat = defaultWheelScale
    ) -> Int? {
        segmentIndex(
            for: point,
            center: center,
            count: count,
            innerRadius: innerRadius(forScale: scale),
            outerRadius: outerRadius(forScale: scale),
            hitMarginOuter: hitMarginOuter(forScale: scale)
        )
    }

    static func segmentIndex(
        for point: CGPoint,
        center: CGPoint,
        count: Int,
        innerRadius: CGFloat,
        outerRadius: CGFloat,
        hitMarginOuter: CGFloat
    ) -> Int? {
        guard count > 0 else { return nil }
        let dx = point.x - center.x
        let dy = point.y - center.y
        let distance = hypot(dx, dy)

        guard distance >= innerRadius, distance <= outerRadius + hitMarginOuter else {
            return nil
        }

        // atan2(dy, dx) in flipped coords: 0 is right (3 o'clock), +pi/2 is down (6 o'clock), -pi/2 is up (12 o'clock).
        // Shift by +pi/2 so 0 radians is 12 o'clock top, increasing clockwise.
        var angle = atan2(dy, dx) + (.pi / 2.0)
        if angle < 0 {
            angle += 2.0 * .pi
        }

        let sector = (2.0 * .pi) / Double(count)
        // Center segment 0 at 12 o'clock by offsetting half a sector
        var adjusted = angle + (sector / 2.0)
        if adjusted >= 2.0 * .pi {
            adjusted -= 2.0 * .pi
        }

        let index = Int(floor(adjusted / sector))
        return max(0, min(count - 1, index))
    }

    static func angleRange(for index: Int, count: Int) -> (startDeg: Double, endDeg: Double) {
        guard count > 0 else { return (0, 360) }
        let sectorDeg = 360.0 / Double(count)
        let halfGap = count > 1 ? (gapDegrees / 2.0) : 0.0
        // Segment 0 centered at -90 deg (12 o'clock in SwiftUI Angle)
        let centerDeg = -90.0 + Double(index) * sectorDeg
        return (centerDeg - sectorDeg / 2.0 + halfGap, centerDeg + sectorDeg / 2.0 - halfGap)
    }

    static func midpoint(for index: Int, count: Int, radius: CGFloat, center: CGPoint) -> CGPoint {
        let sectorDeg = 360.0 / Double(max(1, count))
        let midDeg = -90.0 + Double(index) * sectorDeg
        let rad = midDeg * .pi / 180.0
        return CGPoint(
            x: center.x + cos(rad) * radius,
            y: center.y + sin(rad) * radius
        )
    }
}
