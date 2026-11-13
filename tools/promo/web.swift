// The site's copy of the promotional film: 720×1280 H.264 with its sound, small enough to stream, and a poster frame.
//   swift tools/promo/web.swift <film.mp4> <out dir> [poster second]
// Writes <out dir>/lotus-promo.mp4 (for R2's film/, served by the API) and <out dir>/lotus-promo.jpg (the site's poster).
import AVFoundation
import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers

let args = CommandLine.arguments
guard args.count >= 3 else { fatalError("web.swift <film.mp4> <out dir> [poster second]") }
let film = AVURLAsset(url: URL(fileURLWithPath: args[1]).absoluteURL)
let outDir = URL(fileURLWithPath: args[2]).absoluteURL
let posterAt = args.count > 3 ? Double(args[3])! : 13.5
try FileManager.default.createDirectory(at: outDir, withIntermediateDirectories: true)

// The picture scaled by two thirds; the preset alone would fit a portrait film into a landscape box.
let track = try await film.loadTracks(withMediaType: .video)[0]
let size = try await track.load(.naturalSize)
let scale = 720.0 / size.width
let composition = AVMutableVideoComposition()
composition.renderSize = CGSize(width: 720, height: (size.height * scale).rounded())
composition.frameDuration = CMTime(value: 1, timescale: 30)
let instruction = AVMutableVideoCompositionInstruction()
instruction.timeRange = CMTimeRange(start: .zero, duration: try await film.load(.duration))
let layer = AVMutableVideoCompositionLayerInstruction(assetTrack: track)
layer.setTransform(CGAffineTransform(scaleX: scale, y: scale), at: .zero)
instruction.layerInstructions = [layer]
composition.instructions = [instruction]

let out = outDir.appendingPathComponent("lotus-promo.mp4")
try? FileManager.default.removeItem(at: out)
guard let export = AVAssetExportSession(asset: film, presetName: AVAssetExportPresetHighestQuality) else { fatalError("no export") }
export.videoComposition = composition
export.shouldOptimizeForNetworkUse = true
// The film keeps each sound on a track of its own, and a browser plays only the first: a mix makes them one.
let mix = AVMutableAudioMix()
mix.inputParameters = try await film.loadTracks(withMediaType: .audio).map { AVMutableAudioMixInputParameters(track: $0) }
export.audioMix = mix
try await export.export(to: out, as: .mp4)

let gen = AVAssetImageGenerator(asset: film)
gen.requestedTimeToleranceBefore = .zero
gen.requestedTimeToleranceAfter = .zero
gen.maximumSize = composition.renderSize
let (image, _) = try await gen.image(at: CMTime(seconds: posterAt, preferredTimescale: 600))
let poster = outDir.appendingPathComponent("lotus-promo.jpg")
let dest = CGImageDestinationCreateWithURL(poster as CFURL, UTType.jpeg.identifier as CFString, 1, nil)!
CGImageDestinationAddImage(dest, image, [kCGImageDestinationLossyCompressionQuality: 0.85] as CFDictionary)
CGImageDestinationFinalize(dest)
print("written \(out.path) and \(poster.lastPathComponent)")
