import AppKit
import Foundation

let root = URL(fileURLWithPath: CommandLine.arguments[1])
let files = try FileManager.default.contentsOfDirectory(at: root.appendingPathComponent("source"), includingPropertiesForKeys: nil).filter { $0.pathExtension == "png" }.sorted { $0.lastPathComponent < $1.lastPathComponent }
func canvas(_ w: Int, _ h: Int) -> CGContext { let c = CGContext(data:nil,width:w,height:h,bitsPerComponent:8,bytesPerRow:w*4,space:CGColorSpaceCreateDeviceRGB(),bitmapInfo:CGImageAlphaInfo.premultipliedLast.rawValue)!; c.interpolationQuality = .high; return c }
func save(_ c:CGContext,_ path:String) throws { let b=NSBitmapImageRep(cgImage:c.makeImage()!); try b.representation(using:.png,properties:[:])!.write(to:root.appendingPathComponent(path)) }
func text(_ s:String,_ c:CGContext,_ x:CGFloat,_ y:CGFloat,_ size:CGFloat,_ light:Bool=false) { NSGraphicsContext.saveGraphicsState(); NSGraphicsContext.current=NSGraphicsContext(cgContext:c,flipped:false); (s as NSString).draw(at:NSPoint(x:x,y:CGFloat(c.height)-y-size*1.4),withAttributes:[.font:NSFont(name:"PingFang TC",size:size) ?? NSFont.systemFont(ofSize:size),.foregroundColor:light ? NSColor(calibratedWhite:0.94,alpha:1):NSColor(red:0.40,green:0.25,blue:0.18,alpha:1)]); NSGraphicsContext.restoreGraphicsState() }
var images:[CGImage]=[]
var checks:[[String:Any]]=[]
for f in files {
 let b=NSBitmapImageRep(data:try Data(contentsOf:f))!; let original=b.cgImage!; let c=canvas(original.width,original.height);c.draw(original,in:CGRect(x:0,y:0,width:original.width,height:original.height));let p=c.data!.assumingMemoryBound(to:UInt8.self)
 var l=original.width,r = -1,t=original.height,bt = -1,clear=0
 for y in 0..<original.height {for x in 0..<original.width {if p[(y*original.width+x)*4+3]>0 {l=min(l,x);r=max(r,x);t=min(t,y);bt=max(bt,y)}else{clear+=1}}}
 guard clear>0,r>=l else{fatalError("No transparent artwork: \(f)")}
 let crop=c.makeImage()!.cropping(to:CGRect(x:l,y:t,width:r-l+1,height:bt-t+1))!
 for edge in [512,192] {let o=canvas(edge,edge);let scale=CGFloat(edge)*0.84/CGFloat(max(crop.width,crop.height));let w=CGFloat(crop.width)*scale,h=CGFloat(crop.height)*scale;o.draw(crop,in:CGRect(x:(CGFloat(edge)-w)/2,y:(CGFloat(edge)-h)/2,width:w,height:h));try save(o,"\(edge==512 ? "individual":"individual-192")/\(f.lastPathComponent)");if edge==512{images.append(o.makeImage()!)}}
 checks.append(["file":f.lastPathComponent,"sourceSize":[original.width,original.height],"clearPixels":clear,"crop":[l,t,r-l+1,bt-t+1]])
}
let names=["持盞供養","托盤供養","燃燈供養"]
let rows=max(1,(files.count+2)/3),height=170+rows*450
for dark in [false,true] {let c=canvas(1440,height);c.setFillColor((dark ? NSColor(red:0.12,green:0.16,blue:0.16,alpha:1):NSColor.white).cgColor);c.fill(CGRect(x:0,y:0,width:1440,height:height));text("敦煌善行・敦煌畫院素材試稿",c,45,24,32,dark);text("依小紅書原帖取材 · 朱砂／石青／石綠 · 提高色彩飽和度",c,46,76,19,dark)
 for (i,im) in images.enumerated(){let x=CGFloat(i%3)*470+20,y=CGFloat(i/3)*450+135;c.draw(im,in:CGRect(x:x+40,y:CGFloat(height)-y-350,width:350,height:350));text(i<names.count ? names[i]:files[i].deletingPathExtension().lastPathComponent,c,x+120,y+356,24,dark)}
 text("AI 簡化改編試稿 · 非畫院授權作品 · 尚未接入 App",c,46,CGFloat(height)-43,16,dark);try save(c,"preview/\(dark ? "overview-dark":"overview").png")}
let small=canvas(1180,510)
small.setFillColor(NSColor.white.cgColor);small.fill(CGRect(x:0,y:0,width:1180,height:510))
small.setFillColor(NSColor(red:0.12,green:0.16,blue:0.16,alpha:1).cgColor);small.fill(CGRect(x:590,y:0,width:590,height:510))
text("小尺寸評看：23 / 46 / 92 px",small,24,15,22)
text("相同透明素材・深色底",small,612,15,22,true)
for (i,im) in images.enumerated(){let y=CGFloat(i)*136+75
 for offset:CGFloat in [0,590]{text(names[i],small,offset+18,y+36,17,offset>0)
  for (j,e) in [CGFloat(23),46,92].enumerated(){small.draw(im,in:CGRect(x:offset+160+CGFloat(j)*120,y:510-y-e,width:e,height:e))}
 }}
text("細小供器與多人手勢須放大看；尚未接入 App",small,23,470,15)
try save(small,"preview/size-check.png")
try JSONSerialization.data(withJSONObject:checks,options:[.prettyPrinted,.sortedKeys]).write(to:root.appendingPathComponent("export-checks.json"))
print("Exported \(images.count) transparent sticker(s) at 512 and 192px with two previews.")
