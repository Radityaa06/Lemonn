// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import AppKit
import SwiftUI

struct DragOutFileView: NSViewRepresentable {
    let urls: [URL]
    let label: String
    let subtitle: String

    func makeNSView(context: Context) -> DragOutNSView {
        let view = DragOutNSView()
        view.update(urls: urls, label: label, subtitle: subtitle)
        return view
    }

    func updateNSView(_ nsView: DragOutNSView, context: Context) {
        nsView.update(urls: urls, label: label, subtitle: subtitle)
    }
}

final class DragOutNSView: NSView, NSDraggingSource {
    private var fileURLs: [URL] = []
    private var labelText: String = ""
    private var subtitleText: String = ""
    private var mouseDownEvent: NSEvent?

    private let titleField = NSTextField(labelWithString: "")
    private let subtitleField = NSTextField(labelWithString: "")
    private let iconView = NSImageView()

    override init(frame frameRect: NSRect) {
        super.init(frame: frameRect)
        wantsLayer = true
        layer?.cornerRadius = 10
        layer?.backgroundColor = NSColor.systemGreen.withAlphaComponent(0.14).cgColor
        layer?.borderWidth = 1
        layer?.borderColor = NSColor.systemGreen.withAlphaComponent(0.45).cgColor

        iconView.image = NSImage(systemSymbolName: "doc.on.doc.fill", accessibilityDescription: "Drag file")
        iconView.contentTintColor = .systemGreen
        iconView.translatesAutoresizingMaskIntoConstraints = false

        titleField.font = .systemFont(ofSize: 12, weight: .semibold)
        titleField.lineBreakMode = .byTruncatingMiddle
        titleField.translatesAutoresizingMaskIntoConstraints = false

        subtitleField.font = .systemFont(ofSize: 10, weight: .regular)
        subtitleField.textColor = .secondaryLabelColor
        subtitleField.lineBreakMode = .byTruncatingTail
        subtitleField.translatesAutoresizingMaskIntoConstraints = false

        addSubview(iconView)
        addSubview(titleField)
        addSubview(subtitleField)

        NSLayoutConstraint.activate([
            iconView.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 10),
            iconView.centerYAnchor.constraint(equalTo: centerYAnchor),
            iconView.widthAnchor.constraint(equalToConstant: 18),
            iconView.heightAnchor.constraint(equalToConstant: 18),

            titleField.leadingAnchor.constraint(equalTo: iconView.trailingAnchor, constant: 8),
            titleField.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -8),
            titleField.topAnchor.constraint(equalTo: topAnchor, constant: 6),

            subtitleField.leadingAnchor.constraint(equalTo: titleField.leadingAnchor),
            subtitleField.trailingAnchor.constraint(equalTo: titleField.trailingAnchor),
            subtitleField.topAnchor.constraint(equalTo: titleField.bottomAnchor, constant: 1),
            subtitleField.bottomAnchor.constraint(lessThanOrEqualTo: bottomAnchor, constant: -6)
        ])
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    func update(urls: [URL], label: String, subtitle: String) {
        let urlsChanged = self.fileURLs != urls
        guard urlsChanged || self.labelText != label || self.subtitleText != subtitle else {
            return
        }
        self.fileURLs = urls
        self.labelText = label
        self.subtitleText = subtitle
        titleField.stringValue = label
        subtitleField.stringValue = subtitle
        toolTip = "Drag to drop converted file(s) into Finder, Desktop, Mail, or any app"
        if urlsChanged, let first = urls.first {
            iconView.image = NSWorkspace.shared.icon(forFile: first.path)
        }
    }

    override func mouseDown(with event: NSEvent) {
        mouseDownEvent = event
    }

    override func mouseDragged(with event: NSEvent) {
        guard !fileURLs.isEmpty else { return }
        let items: [NSDraggingItem] = fileURLs.enumerated().map { idx, url in
            let item = NSDraggingItem(pasteboardWriter: url as NSURL)
            let icon = NSWorkspace.shared.icon(forFile: url.path)
            icon.size = NSSize(width: 40, height: 40)
            let origin = NSPoint(x: 12 + CGFloat(idx * 4), y: max(4, (bounds.height - 40) / 2))
            item.setDraggingFrame(NSRect(origin: origin, size: icon.size), contents: icon)
            return item
        }
        beginDraggingSession(with: items, event: mouseDownEvent ?? event, source: self)
    }

    func draggingSession(_ session: NSDraggingSession, sourceOperationMaskFor context: NSDraggingContext) -> NSDragOperation {
        context == .outsideApplication ? .copy : [.copy, .move]
    }
}
