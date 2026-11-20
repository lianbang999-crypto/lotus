import AppKit
import Foundation
let root = URL(fileURLWithPath:CommandLine.arguments[1])
let urls = try FileManager.default.contentsOfDirectory(at:root.appendingPathComponent("source"),includingPropertiesForKeys:nil).filter{$0.pathExtension == "png"}.sorted{$0.lastPathComponent<$1.lastPathComponent}
let w=1200,h=((urls.count+3)/4)*340
let c=CGContext(data:nil,width:w,height:h,bitsPerComponent:8,bytesPerRow:w*4,space:CGColorSpaceCreateDeviceRGB(),bitmapInfo:CGImageAlphaInfo.premultipliedLast.rawValue)!
c.setFillColor(NSColor.white.cgColor);c.fill(CGRect(x:0,y:0,width:w,height:h));c.interpolationQuality = .high
for(i,u) in urls.enumerated(){let im=NSBitmapImageRep(data:try Data(contentsOf:u))!.cgImage!;let x=CGFloat(i%4)*300,y=CGFloat(i/4)*340;let s=CGFloat(280)/CGFloat(max(im.width,im.height));let iw=CGFloat(im.width)*s,ih=CGFloat(im.height)*s;c.draw(im,in:CGRect(x:x+(300-iw)/2,y:CGFloat(h)-y-290,width:iw,height:ih));NSGraphicsContext.saveGraphicsState();NSGraphicsContext.current=NSGraphicsContext(cgContext:c,flipped:false);(u.deletingPathExtension().lastPathComponent as NSString).draw(at:NSPoint(x:x+20,y:CGFloat(h)-y-325),withAttributes:[.font:NSFont.systemFont(ofSize:18),.foregroundColor:NSColor.black]);NSGraphicsContext.restoreGraphicsState()}
try NSBitmapImageRep(cgImage:c.makeImage()!).representation(using:.png,properties:[:])!.write(to:root.appendingPathComponent("preview/work-in-progress.png"))
