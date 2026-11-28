// Reads the symbols QrCodeTest writes under app/build/qr-dump (a first line of the words, then rows of 0 and 1), draws
// each with its quiet zone and asks macOS's own barcode reader (Vision) what it says. A symbol read back as anything but
// its words is a failure.
//
//   ./gradlew :app:testSiteDebugUnitTest --tests "*QrCodeTest*" && swift tools/share/qr_check.swift app/build/qr-dump
import Foundation
import CoreGraphics
import Vision

let dir = CommandLine.arguments[1]
var failed = 0
let files = try FileManager.default.contentsOfDirectory(atPath: dir).filter { $0.hasSuffix(".txt") }.sorted()
for f in files {
    let lines = try String(contentsOfFile: dir + "/" + f, encoding: .utf8).split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
    let words = lines[0]
    let rows = lines.dropFirst().filter { !$0.isEmpty }
    let n = rows.count
    let scale = 8, quiet = 4
    let side = (n + 2 * quiet) * scale
    let ctx = CGContext(data: nil, width: side, height: side, bitsPerComponent: 8, bytesPerRow: 0,
                        space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)!
    ctx.setFillColor(gray: 1, alpha: 1)
    ctx.fill(CGRect(x: 0, y: 0, width: side, height: side))
    ctx.setFillColor(gray: 0, alpha: 1)
    for (r, row) in rows.enumerated() {
        for (c, ch) in row.enumerated() where ch == "1" {
            ctx.fill(CGRect(x: (c + quiet) * scale, y: side - (r + quiet + 1) * scale, width: scale, height: scale))
        }
    }
    let request = VNDetectBarcodesRequest()
    request.symbologies = [.qr]
    try VNImageRequestHandler(cgImage: ctx.makeImage()!, options: [:]).perform([request])
    let read = request.results?.first?.payloadStringValue
    let ok = read == words
    if !ok { failed += 1 }
    print("\(ok ? "ok  " : "FAIL") \(f) \(n)×\(n) \(read ?? "(nothing read)")")
}
exit(failed == 0 ? 0 : 1)
