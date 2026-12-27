// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.

import SwiftUI

struct MetadataInspectorView: View {
    @ObservedObject var appState: AppState

    private var filteredEntries: [MetadataEntry] {
        let query = appState.metadataSearchText.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if query.isEmpty { return appState.inspectedMetadata }
        return appState.inspectedMetadata.filter {
            $0.group.lowercased().contains(query) ||
            $0.key.lowercased().contains(query) ||
            $0.value.lowercased().contains(query)
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Privacy & Metadata Inspector", systemImage: "lock.shield")
                .font(.headline)

            if let job = appState.selectedJob {
                Text("Inspecting: \(job.inputURL.lastPathComponent)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)

                TextField("Filter EXIF, GPS, Author, Camera...", text: $appState.metadataSearchText)
                    .textFieldStyle(.roundedBorder)

                if appState.isInspectingMetadata {
                    ProgressView("Reading metadata...")
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding()
                } else if filteredEntries.isEmpty {
                    Text("No metadata tags found (or filtered out).")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .padding(.vertical, 12)
                } else {
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 6) {
                            ForEach(filteredEntries) { entry in
                                HStack(alignment: .top, spacing: 8) {
                                    Text(entry.group)
                                        .font(.caption2.weight(.semibold))
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 2)
                                        .background(Color.lemonAccent.opacity(0.15))
                                        .foregroundStyle(Color.lemonAccent)
                                        .clipShape(RoundedRectangle(cornerRadius: 4))
                                        .frame(width: 72, alignment: .leading)

                                    Text(entry.key)
                                        .font(.caption.weight(.medium))
                                        .frame(width: 105, alignment: .leading)
                                        .lineLimit(2)

                                    Text(entry.value)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .textSelection(.enabled)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                }
                                Divider()
                            }
                        }
                    }
                    .frame(minHeight: 220, maxHeight: 340)
                }

                Text("Click 'Strip Metadata' below to create a clean copy with EXIF, GPS, Author, and Camera serial tags removed.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else {
                Text("Select or drop a file on the left to inspect its hidden EXIF, GPS, PDF, and media metadata.")
                    .font(.callout)
                    .foregroundStyle(.secondary)
                    .padding(.vertical, 24)
            }
        }
    }
}
