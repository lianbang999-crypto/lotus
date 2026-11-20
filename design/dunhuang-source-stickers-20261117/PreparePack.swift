import AppKit
import CoreGraphics
import Foundation

struct StickerInfo: Decodable {
    let id: String
    let name: String
    let cave: String
    let period: String
    let detail: String
    let keep: String
    let simplify: String
}
struct SourceFile: Decodable { let items: [StickerInfo] }

let root = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
let items = try JSONDecoder().decode(SourceFile.self, from: Data(contentsOf: root.appendingPathComponent("sources.json"))).items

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

func fit(_ image: CGImage, _ c: CGContext, x: CGFloat, top: CGFloat, width: CGFloat, height: CGFloat) {
    let ratio = min(width / CGFloat(image.width), height / CGFloat(image.height))
    let w = CGFloat(image.width) * ratio, h = CGFloat(image.height) * ratio
    draw(image, c, x: x + (width - w) / 2, top: top + (height - h) / 2, width: w, height: h)
}
func paragraph(_ words: String, _ c: CGContext, x: CGFloat, top: CGFloat, width: CGFloat, height: CGFloat, size: CGFloat, hex: UInt32 = 0x674A37) {
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(cgContext: c, flipped: false)
    let style = NSMutableParagraphStyle()
    style.lineSpacing = 5
    let font = NSFont(name: "PingFang TC", size: size) ?? NSFont.systemFont(ofSize: size)
    NSString(string: words).draw(in: CGRect(x: x, y: CGFloat(c.height) - top - height, width: width, height: height), withAttributes: [.font: font, .foregroundColor: NSColor(cgColor: color(hex))!, .paragraphStyle: style])
    NSGraphicsContext.restoreGraphicsState()
}

for (name, background, ink) in [("overview", UInt32(0xFFFFFF), UInt32(0x674A37)), ("overview-dark", UInt32(0x262E2F), UInt32(0xEFE3CC))] {
    let c = canvas(1200, 1270)
    fill(c, background)
    text("敦煌・畫中日常", c, x: 52, top: 28, size: 36, hex: ink, serif: true)
    text("首批九枚 · 每枚對應一處已核對的壁畫局部", c, x: 53, top: 84, size: 18, hex: ink)
    for (i, item) in items.enumerated() {
        let x = CGFloat(i % 3) * 390 + 15, y = CGFloat(i / 3) * 355 + 130
        draw(normalized[i], c, x: x + 47, top: y, width: 290, height: 290)
        text(String(format: "%02d", i + 1) + "  " + item.name, c, x: x + 105, top: y + 290, size: 21, hex: ink)
        text(item.cave + " · " + item.period, c, x: x + 95, top: y + 323, size: 15, hex: ink)
    }
    text("AI 簡化重繪 · 透明素材 · 非官方作品／文物復原 · 尚未接入 App", c, x: 53, top: 1222, size: 15, hex: ink)
    try save(c.makeImage()!, "preview/\(name).png")
}

for page in 0..<3 {
    let c = canvas(1320, 1510)
    fill(c, 0xFFFFFF)
    text("從原畫到貼紙", c, x: 44, top: 26, size: 36, serif: true)
    text("敦煌・畫中日常  \(page + 1)/3", c, x: 920, top: 35, size: 22)
    text("左：原畫局部　中：簡化新稿　右：保留與刪減", c, x: 45, top: 83, size: 18)
    for row in 0..<3 {
        let i = page * 3 + row, item = items[i], y = CGFloat(row) * 440 + 133
        fill(c, 0xEAE5DA, CGRect(x: 44, y: CGFloat(c.height) - y - 1, width: 1232, height: 1))
        text(String(format: "%02d", i + 1) + "  " + item.name, c, x: 46, top: y + 12, size: 23, serif: true)
        text(item.cave + " · " + item.period, c, x: 360, top: y + 17, size: 17)
        let original = try load(root.appendingPathComponent(item.detail))
        fit(original, c, x: 45, top: y + 64, width: 300, height: 325)
        text("→", c, x: 365, top: y + 202, size: 30)
        draw(normalized[i], c, x: 405, top: y + 60, width: 345, height: 345)
        paragraph("保留\n" + item.keep, c, x: 815, top: y + 74, width: 435, height: 125, size: 20)
        paragraph("設計刪減\n" + item.simplify, c, x: 815, top: y + 215, width: 435, height: 175, size: 18, hex: 0x847364)
    }
    text("原照片僅作來源研究與對照；新圖為 AI 簡化重繪，不宣稱復原原色。完整出處見 sources.json。", c, x: 45, top: 1463, size: 15)
    try save(c.makeImage()!, "preview/comparison-\(page + 1).png")
}

let c = canvas(1800, 1860)
fill(c, 0xFFFFFF)
text("敦煌・畫中日常：原畫 → 貼紙", c, x: 45, top: 26, size: 39, serif: true)
text("五處洞窟、九枚對照；先核原畫，保留人物動作、衣式與器物，再作簡化。", c, x: 46, top: 88, size: 20)
for (i, item) in items.enumerated() {
    let x = CGFloat(i % 3) * 585 + 22, y = CGFloat(i / 3) * 555 + 151
    text(String(format: "%02d", i + 1) + "  " + item.name, c, x: x + 20, top: y, size: 24, serif: true)
    text(item.cave + " · " + item.period, c, x: x + 20, top: y + 41, size: 18)
    let original = try load(root.appendingPathComponent(item.detail))
    fit(original, c, x: x + 15, top: y + 90, width: 225, height: 315)
    text("→", c, x: x + 255, top: y + 225, size: 27)
    draw(normalized[i], c, x: x + 295, top: y + 98, width: 255, height: 255)
    paragraph(item.keep, c, x: x + 20, top: y + 425, width: 520, height: 90, size: 18)
}
text("原畫照片供本地研究；新稿非官方作品、非文物復原。尚未接入 App。", c, x: 45, top: 1811, size: 19)
try save(c.makeImage()!, "preview/source-comparison.png")

let sizes = canvas(1100, 1080)
fill(sizes, 0xFFFFFF)
fill(sizes, 0x262E2F, CGRect(x: 550, y: 0, width: 550, height: 1080))
text("小尺寸檢查", sizes, x: 24, top: 22, size: 27, serif: true)
text("23 / 46 / 92 px", sizes, x: 310, top: 33, size: 16)
text("深色底 · 相同尺寸", sizes, x: 580, top: 28, size: 24, hex: 0xEFE3CC)
for (i, item) in items.enumerated() {
    let y = CGFloat(i) * 104 + 92
    text(item.name, sizes, x: 22, top: y + 27, size: 16)
    for offset in [CGFloat(0), CGFloat(550)] {
        for (j, edge) in [CGFloat(23), CGFloat(46), CGFloat(92)].enumerated() {
            draw(normalized[i], sizes, x: offset + 150 + CGFloat(j) * 120, top: y + (96 - edge) / 2, width: edge, height: edge)
        }
    }
}
text("46 px = 23 dp @2×。多人場景在月格只見概貌，細節須放大看。", sizes, x: 25, top: 1041, size: 14)
try save(sizes.makeImage()!, "preview/size-check.png")

try JSONSerialization.data(withJSONObject: ["stickers": checks, "count": checks.count, "derivatives": "crop transparent margins, fit within 86% of 512 and 192 pixel square; preserve alpha", "runtimeVerified": false], options: [.prettyPrinted, .sortedKeys]).write(to: root.appendingPathComponent("verification.json"))
print("Prepared \(items.count) source-matched stickers, 512/192 px RGBA, and seven previews.")

