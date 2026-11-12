// Cuts the screen recordings that clips.json names into JPEG frames, at its fps and width:
//   swift tools/promo/extract.swift <clips.json> <footage dir> <out dir>
// Each clip goes to <out dir>/<name>/00000.jpg on, from its first segment's start to its last segment's end.
import AVFoundation
import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers

let args = CommandLine.arguments
let config = try JSONSerialization.jsonObject(with: Data(contentsOf: URL(fileURLWithPath: args[1]))) as! [String: Any]
let footage = URL(fileURLWithPath: args[2])
let out = URL(fileURLWithPath: args[3])
let fps = config["fps"] as! Double
let width = config["width"] as! Double

for (name, value) in config["clips"] as! [String: Any] {
    let clip = value as! [String: Any]
    let segs = clip["segs"] as! [[Double]]
    let from = segs.map { $0[0] }.min()!, to = segs.map { $0[1] }.max()!
    let asset = AVURLAsset(url: footage.appendingPathComponent(clip["file"] as! String))
    let gen = AVAssetImageGenerator(asset: asset)
    gen.requestedTimeToleranceBefore = .zero
    gen.requestedTimeToleranceAfter = .zero
    gen.maximumSize = CGSize(width: width, height: width * 4)
    let dir = out.appendingPathComponent(name)
    try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    let count = Int(((to - from) * fps).rounded(.up)) + 1
    for i in 0..<count {
        let t = CMTime(seconds: from + Double(i) / fps, preferredTimescale: 6000)
        let (image, _) = try await gen.image(at: t)
        let file = dir.appendingPathComponent(String(format: "%05d.jpg", i))
        let dest = CGImageDestinationCreateWithURL(file as CFURL, UTType.jpeg.identifier as CFString, 1, nil)!
        CGImageDestinationAddImage(dest, image, [kCGImageDestinationLossyCompressionQuality: 0.92] as CFDictionary)
        CGImageDestinationFinalize(dest)
    }
    print("\(name): \(count) frames")
}
