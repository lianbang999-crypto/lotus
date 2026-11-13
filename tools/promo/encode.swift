// Makes the promo's MP4 from its frames and sounds, with the Mac's own AVFoundation (nothing to install):
//   swift tools/promo/encode.swift <frames dir> <cues.json> <sounds dir> <out.mp4>
// The frames are 00000.jpg on, at cues.json's fps; each cue puts one sound (a file in <sounds dir>) at its second.
import AVFoundation
import CoreGraphics
import Foundation
import ImageIO

let args = CommandLine.arguments
guard args.count == 5 else { fatalError("encode.swift <frames dir> <cues.json> <sounds dir> <out.mp4>") }
let framesDir = URL(fileURLWithPath: args[1])
let cues = try JSONSerialization.jsonObject(with: Data(contentsOf: URL(fileURLWithPath: args[2]))) as! [String: Any]
let soundsDir = URL(fileURLWithPath: args[3])
let out = URL(fileURLWithPath: args[4])
let fps = Int32(cues["fps"] as! Int)

let frames = try FileManager.default.contentsOfDirectory(atPath: framesDir.path).filter { $0.hasSuffix(".jpg") }.sorted()
guard let first = frames.first,
      let src0 = CGImageSourceCreateWithURL(framesDir.appendingPathComponent(first) as CFURL, nil),
      let img0 = CGImageSourceCreateImageAtIndex(src0, 0, nil) else { fatalError("no frames in \(framesDir.path)") }
let width = img0.width, height = img0.height

// 1. The picture alone, H.264.
let silent = out.deletingLastPathComponent().appendingPathComponent(".promo-silent.mp4")
try? FileManager.default.removeItem(at: silent)
let writer = try AVAssetWriter(outputURL: silent, fileType: .mp4)
let input = AVAssetWriterInput(mediaType: .video, outputSettings: [
    AVVideoCodecKey: AVVideoCodecType.h264,
    AVVideoWidthKey: width,
    AVVideoHeightKey: height,
    AVVideoCompressionPropertiesKey: [
        AVVideoAverageBitRateKey: 12_000_000,
        AVVideoProfileLevelKey: AVVideoProfileLevelH264HighAutoLevel,
        AVVideoMaxKeyFrameIntervalKey: Int(fps) * 2,
    ],
])
input.expectsMediaDataInRealTime = false
let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: [
    kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
    kCVPixelBufferWidthKey as String: width,
    kCVPixelBufferHeightKey as String: height,
])
writer.add(input)
writer.startWriting()
writer.startSession(atSourceTime: .zero)

for (i, name) in frames.enumerated() {
    while !input.isReadyForMoreMediaData { usleep(2000) }
    guard let src = CGImageSourceCreateWithURL(framesDir.appendingPathComponent(name) as CFURL, nil),
          let image = CGImageSourceCreateImageAtIndex(src, 0, nil) else { fatalError("cannot read \(name)") }
    var buffer: CVPixelBuffer?
    CVPixelBufferPoolCreatePixelBuffer(nil, adaptor.pixelBufferPool!, &buffer)
    guard let pb = buffer else { fatalError("no pixel buffer") }
    CVPixelBufferLockBaseAddress(pb, [])
    let ctx = CGContext(data: CVPixelBufferGetBaseAddress(pb), width: width, height: height, bitsPerComponent: 8,
                        bytesPerRow: CVPixelBufferGetBytesPerRow(pb), space: CGColorSpace(name: CGColorSpace.sRGB)!,
                        bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue)!
    ctx.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
    CVPixelBufferUnlockBaseAddress(pb, [])
    adaptor.append(pb, withPresentationTime: CMTime(value: CMTimeValue(i), timescale: fps))
}
input.markAsFinished()
let done = DispatchSemaphore(value: 0)
writer.finishWriting { done.signal() }
done.wait()
guard writer.status == .completed else { fatalError("writing failed: \(String(describing: writer.error))") }

// 2. The sounds laid in where the cues say, each on a track of its own so none moves another, then mixed to one.
let composition = AVMutableComposition()
let picture = AVURLAsset(url: silent)
let pictureTrack = try await picture.loadTracks(withMediaType: .video)[0]
let length = try await picture.load(.duration)
let videoTrack = composition.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid)!
try videoTrack.insertTimeRange(CMTimeRange(start: .zero, duration: length), of: pictureTrack, at: .zero)
for cue in cues["cues"] as! [[String: Any]] {
    let sound = AVURLAsset(url: soundsDir.appendingPathComponent(cue["file"] as! String))
    let soundTrack = try await sound.loadTracks(withMediaType: .audio)[0]
    let at = CMTime(seconds: cue["t"] as! Double, preferredTimescale: 44100)
    var dur = try await sound.load(.duration)
    if CMTimeAdd(at, dur) > length { dur = CMTimeSubtract(length, at) }
    if dur <= .zero { continue }
    let track = composition.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid)!
    try track.insertTimeRange(CMTimeRange(start: .zero, duration: dur), of: soundTrack, at: at)
}
try? FileManager.default.removeItem(at: out)
// The sounds are mixed to AAC; the picture is encoded once more at the highest quality.
guard let export = AVAssetExportSession(asset: composition, presetName: AVAssetExportPresetHighestQuality) else { fatalError("no export") }
// Mixed down to one track: a browser or a phone plays only a file's first.
let mix = AVMutableAudioMix()
mix.inputParameters = composition.tracks(withMediaType: .audio).map { AVMutableAudioMixInputParameters(track: $0) }
export.audioMix = mix
try await export.export(to: out, as: .mp4)
try? FileManager.default.removeItem(at: silent)
print("written \(out.path): \(frames.count) frames at \(fps) fps, \(width)×\(height)")
