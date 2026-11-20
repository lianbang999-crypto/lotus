import AppKit
import CoreGraphics
import Foundation

struct StickerInfo: Decodable {
    let id: String
    let name: String
}
struct PromptFile: Decodable { let stickers: [StickerInfo] }

let root = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
let items = try JSONDecoder().decode(PromptFile.self, from: Data(contentsOf: root.appendingPathComponent("prompts.json"))).stickers

func load(_ url: URL) throws -> CGImage {
    guard let source = CGImageSourceCreateWithURL(url as CFURL, nil), let image = CGImageSourceCreateImageAtIndex(source, 0, nil) else {
        throw NSError(domain: "StickerPack", code: 1, userInfo: [NSLocalizedDescriptionKey: "Cannot open \(url.path)"])
    }
    return image
}
func canvas(_ width: Int, _ height: Int) -> CGContext {
    let context = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
    context.interpolationQuality = .high
    return context
}
func save(_ image: CGImage, _ path: String) throws {
    let rep = NSBitmapImageRep(cgImage: image)
    guard let data = rep.representation(using: .png, properties: [:]) else { throw NSError(domain: "StickerPack", code: 2) }
    try data.write(to: root.appendingPathComponent(path))
}
func color(_ hex: UInt32) -> CGColor {
    CGColor(red: CGFloat((hex >> 16) & 255) / 255, green: CGFloat((hex >> 8) & 255) / 255, blue: CGFloat(hex & 255) / 255, alpha: 1)
}
func fill(_ context: CGContext, _ hex: UInt32, _ rect: CGRect? = nil) {
    context.setFillColor(color(hex))
    context.fill(rect ?? CGRect(x: 0, y: 0, width: context.width, height: context.height))
}
func draw(_ image: CGImage, _ context: CGContext, x: CGFloat, top: CGFloat, width: CGFloat, height: CGFloat) {
    context.draw(image, in: CGRect(x: x, y: CGFloat(context.height) - top - height, width: width, height: height))
}
func text(_ words: String, _ context: CGContext, x: CGFloat, top: CGFloat, size: CGFloat, hex: UInt32 = 0x674A37, serif: Bool = false) {
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(cgContext: context, flipped: false)
    let font = NSFont(name: serif ? "Songti TC" : "PingFang TC", size: size) ?? NSFont.systemFont(ofSize: size)
    NSString(string: words).draw(at: NSPoint(x: x, y: CGFloat(context.height) - top - size * 1.35), withAttributes: [.font: font, .foregroundColor: NSColor(cgColor: color(hex))!])
    NSGraphicsContext.restoreGraphicsState()
}

var normalized: [CGImage] = []
var checks: [[String: Any]] = []
for item in items {
    let original = try load(root.appendingPathComponent("source/\(item.id).png"))
    let decoded = canvas(original.width, original.height)
    decoded.draw(original, in: CGRect(x: 0, y: 0, width: original.width, height: original.height))
    let bytes = decoded.data!.assumingMemoryBound(to: UInt8.self)
    var left = original.width, right = -1, bottom = original.height, top = -1
    var clear = 0, opaque = 0, partial = 0
    for y in 0..<original.height {
        for x in 0..<original.width {
            let alpha = bytes[(y * original.width + x) * 4 + 3]
            if alpha == 0 { clear += 1 }
            else {
                if alpha == 255 { opaque += 1 } else { partial += 1 }
                left = min(left, x); right = max(right, x)
                bottom = min(bottom, y); top = max(top, y)
            }
        }
    }
    guard clear > 0, opaque > 0, right >= left else { throw NSError(domain: "StickerPack", code: 3) }
    let bounds = CGRect(x: left, y: bottom, width: right - left + 1, height: top - bottom + 1)
    // Cropping and padding only: retain the generator's alpha, colors and holes unchanged.
    guard let cropped = decoded.makeImage()?.cropping(to: bounds) else { throw NSError(domain: "StickerPack", code: 4) }
    var outputs: [String] = []
    for size in [512, 192] {
        let out = canvas(size, size)
        let scale = CGFloat(size) * 0.86 / max(bounds.width, bounds.height)
        let w = bounds.width * scale, h = bounds.height * scale
        out.draw(cropped, in: CGRect(x: (CGFloat(size) - w) / 2, y: (CGFloat(size) - h) / 2, width: w, height: h))
        let image = out.makeImage()!
        let path = size == 512 ? "individual/\(item.id).png" : "individual-192/\(item.id).png"
        try save(image, path)
        outputs.append(path)
        if size == 512 { normalized.append(image) }
    }
    checks.append(["id": item.id, "name": item.name, "sourceSize": [original.width, original.height], "sourceBounds": [left, bottom, Int(bounds.width), Int(bounds.height)], "transparentPixels": clear, "opaquePixels": opaque, "partialAlphaPixels": partial, "outputs": outputs])
}

for (name, background, ink) in [("overview", UInt32(0xFFFFFF), UInt32(0x674A37)), ("overview-dark", UInt32(0x242C2C), UInt32(0xEFE3CC))] {
    let c = canvas(1200, 1160)
    fill(c, background)
    text("敦煌・人間小事", c, x: 52, top: 28, size: 36, hex: ink, serif: true)
    text("由視頻的礦物色與線描延展的原創手帳貼紙 · 十二枚", c, x: 53, top: 82, size: 17, hex: ink)
    for (i, item) in items.enumerated() {
        let x = CGFloat(i % 4) * 290 + 25, y = CGFloat(i / 4) * 325 + 132
        draw(normalized[i], c, x: x + 12, top: y, width: 260, height: 260)
        text(String(format: "%02d", i + 1) + "  " + item.name, c, x: x + 76, top: y + 270, size: 19, hex: ink)
    }
    text("透明 PNG · 無白色貼紙邊 · 圖稿預覽，尚未接入 App", c, x: 53, top: 1100, size: 15, hex: ink)
    try save(c.makeImage()!, "preview/\(name).png")
}

let sizes = canvas(1100, 1390)
fill(sizes, 0xFFFFFF)
fill(sizes, 0x242C2C, CGRect(x: 550, y: 0, width: 550, height: 1390))
text("小尺寸檢查", sizes, x: 30, top: 22, size: 28, serif: true)
text("23 / 46 / 92 px", sizes, x: 310, top: 33, size: 16)
text("深色底 · 相同尺寸", sizes, x: 580, top: 28, size: 24, hex: 0xEFE3CC)
for (i, item) in items.enumerated() {
    let y = CGFloat(i) * 104 + 92
    text(item.name, sizes, x: 22, top: y + 27, size: 17)
    for offset in [CGFloat(0), CGFloat(550)] {
        for (j, edge) in [CGFloat(23), CGFloat(46), CGFloat(92)].enumerated() {
            draw(normalized[i], sizes, x: offset + 150 + CGFloat(j) * 120, top: y + (96 - edge) / 2, width: edge, height: edge)
        }
    }
}
text("46 px 對應 23 dp @2×；這是素材預覽，非 Android 實機截圖。", sizes, x: 25, top: 1351, size: 14)
try save(sizes.makeImage()!, "preview/size-check.png")

let calendar = canvas(1120, 1145)
fill(calendar, 0xFFFFFF)
text("十一月", calendar, x: 40, top: 28, size: 34, serif: true)
text("月曆使用尺度示意 · 貼紙 46 px（23 dp @2×）", calendar, x: 40, top: 82, size: 17)
let week = ["一", "二", "三", "四", "五", "六", "日"]
let cellW: CGFloat = 148, cellH: CGFloat = 145, x0: CGFloat = 42, y0: CGFloat = 180
for i in 0..<7 { text(week[i], calendar, x: x0 + CGFloat(i) * cellW + 60, top: 138, size: 17) }
for slot in 0..<42 {
    let x = x0 + CGFloat(slot % 7) * cellW, y = y0 + CGFloat(slot / 7) * cellH
    calendar.setStrokeColor(color(0xE8E6E1)); calendar.setLineWidth(1)
    calendar.stroke(CGRect(x: x, y: CGFloat(calendar.height) - y - cellH, width: cellW, height: cellH))
    let day = slot - 5
    if day >= 1 && day <= 30 { text(String(day), calendar, x: x + 12, top: y + 8, size: 19) }
    if slot >= 6 && slot < 18 {
        draw(normalized[slot - 6], calendar, x: x + 77, top: y + 73, width: 46, height: 46)
    }
}
text("僅示意貼紙在日格中的大小與留白，不代表 App 已接入。", calendar, x: 42, top: 1087, size: 15)
try save(calendar.makeImage()!, "preview/calendar-scale.png")
try JSONSerialization.data(withJSONObject: ["stickers": checks, "count": checks.count, "derivatives": "crop transparent margins, fit within 86% of 512 and 192 pixel square; preserve alpha", "runtimeVerified": false], options: [.prettyPrinted, .sortedKeys]).write(to: root.appendingPathComponent("verification.json"))
print("Prepared \(items.count) stickers, 512/192 px RGBA, and 4 previews.")
