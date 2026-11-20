import AppKit
import AVFoundation
import Foundation

let output = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
try FileManager.default.createDirectory(at: output, withIntermediateDirectories: true)
var metadata: [[String: Any]] = []

func writePNG(_ image: CGImage, to url: URL) throws {
    let rep = NSBitmapImageRep(cgImage: image)
    guard let data = rep.representation(using: .png, properties: [:]) else {
        throw NSError(domain: "FrameResearch", code: 1)
    }
    try data.write(to: url)
}

for (index, path) in CommandLine.arguments.dropFirst(2).enumerated() {
    let asset = AVURLAsset(url: URL(fileURLWithPath: path))
    let duration = try await asset.load(.duration).seconds
    let generator = AVAssetImageGenerator(asset: asset)
    generator.appliesPreferredTrackTransform = true
    generator.maximumSize = CGSize(width: 1400, height: 1400)
    generator.requestedTimeToleranceBefore = .zero
    generator.requestedTimeToleranceAfter = .zero
    let prefix = "video-\(index + 1)"
    let times = stride(from: 0.0, to: duration, by: 2.0).map { $0 }
    var frames: [(Double, CGImage)] = []
    for second in times {
        let result = try await generator.image(at: CMTime(seconds: second, preferredTimescale: 600))
        try writePNG(result.image, to: output.appendingPathComponent(String(format: "%@-%06.1fs.png", prefix, second)))
        frames.append((second, result.image))
    }
    let columns = 4, perPage = 16, tileW = 320, tileH = 355
    for page in 0..<Int(ceil(Double(frames.count) / Double(perPage))) {
        let slice = Array(frames.dropFirst(page * perPage).prefix(perPage))
        let rows = Int(ceil(Double(slice.count) / Double(columns)))
        let image = NSImage(size: NSSize(width: columns * tileW, height: rows * tileH))
        image.lockFocusFlipped(true)
        NSColor(calibratedWhite: 0.94, alpha: 1).setFill()
        NSRect(x: 0, y: 0, width: columns * tileW, height: rows * tileH).fill()
        for (i, frame) in slice.enumerated() {
            let x = CGFloat(i % columns * tileW), y = CGFloat(i / columns * tileH)
            let scale = min(CGFloat(tileW - 12) / CGFloat(frame.1.width), CGFloat(tileH - 33) / CGFloat(frame.1.height))
            let w = CGFloat(frame.1.width) * scale, h = CGFloat(frame.1.height) * scale
            let thumb = NSImage(cgImage: frame.1, size: NSSize(width: frame.1.width, height: frame.1.height))
            thumb.draw(in: NSRect(x: x + (CGFloat(tileW) - w) / 2, y: y + 4, width: w, height: h))
            NSString(string: String(format: "%@ · %.1f s", prefix, frame.0)).draw(at: NSPoint(x: x + 8, y: y + CGFloat(tileH - 25)), withAttributes: [.font: NSFont.systemFont(ofSize: 16), .foregroundColor: NSColor.black])
        }
        image.unlockFocus()
        guard let cg = image.cgImage(forProposedRect: nil, context: nil, hints: nil) else { throw NSError(domain: "FrameResearch", code: 2) }
        try writePNG(cg, to: output.appendingPathComponent("\(prefix)-contact-\(page + 1).png"))
    }
    metadata.append(["file": path, "durationSeconds": duration, "intervalSeconds": 2, "frames": frames.count])
    print("\(prefix): \(duration) seconds; \(frames.count) frames")
}
try JSONSerialization.data(withJSONObject: metadata, options: [.prettyPrinted, .sortedKeys]).write(to: output.appendingPathComponent("video-metadata.json"))
