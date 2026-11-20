import AppKit
import Foundation

let root=URL(fileURLWithPath:CommandLine.arguments[1])
let manifest=try JSONSerialization.jsonObject(with:Data(contentsOf:root.appendingPathComponent("sources.json"))) as! [String:Any]
let items=manifest["items"] as! [[String:Any]]
precondition(items.count==24)
func canvas(_ w:Int,_ h:Int)->CGContext{let c=CGContext(data:nil,width:w,height:h,bitsPerComponent:8,bytesPerRow:w*4,space:CGColorSpaceCreateDeviceRGB(),bitmapInfo:CGImageAlphaInfo.premultipliedLast.rawValue)!;c.interpolationQuality = .high;return c}
func save(_ c:CGContext,_ path:String)throws{try NSBitmapImageRep(cgImage:c.makeImage()!).representation(using:.png,properties:[:])!.write(to:root.appendingPathComponent(path))}
func text(_ s:String,_ c:CGContext,_ x:CGFloat,_ y:CGFloat,_ size:CGFloat,_ dark:Bool=false){NSGraphicsContext.saveGraphicsState();NSGraphicsContext.current=NSGraphicsContext(cgContext:c,flipped:false);(s as NSString).draw(at:NSPoint(x:x,y:CGFloat(c.height)-y-size*1.4),withAttributes:[.font:NSFont(name:"PingFang TC",size:size) ?? NSFont.systemFont(ofSize:size),.foregroundColor:dark ? NSColor(calibratedWhite:0.94,alpha:1):NSColor(red:0.38,green:0.24,blue:0.17,alpha:1)]);NSGraphicsContext.restoreGraphicsState()}
var images:[CGImage]=[],checks:[[String:Any]]=[]
for item in items {
 let id=item["id"] as! String
 let url=root.appendingPathComponent("source/\(id).png")
 let source=NSBitmapImageRep(data:try Data(contentsOf:url))!.cgImage!
 let c=canvas(source.width,source.height);c.draw(source,in:CGRect(x:0,y:0,width:source.width,height:source.height))
 let p=c.data!.assumingMemoryBound(to:UInt8.self)
 var l=source.width,r = -1,t=source.height,b = -1,clear=0
 for y in 0..<source.height{for x in 0..<source.width{if p[(y*source.width+x)*4+3]>0{l=min(l,x);r=max(r,x);t=min(t,y);b=max(b,y)}else{clear+=1}}}
 precondition(clear>0 && r>=l,"Missing transparency: \(id)")
 let crop=c.makeImage()!.cropping(to:CGRect(x:l,y:t,width:r-l+1,height:b-t+1))!
 for edge in [512,192]{let out=canvas(edge,edge),scale=CGFloat(edge)*0.90/CGFloat(max(crop.width,crop.height));let w=CGFloat(crop.width)*scale,h=CGFloat(crop.height)*scale;out.draw(crop,in:CGRect(x:(CGFloat(edge)-w)/2,y:(CGFloat(edge)-h)/2,width:w,height:h));try save(out,"\(edge==512 ? "individual":"individual-192")/\(id).png");if edge==512{images.append(out.makeImage()!)}}
 checks.append(["id":id,"source_size":[source.width,source.height],"clear_source_pixels":clear,"alpha_bounds":[l,t,r-l+1,b-t+1],"visible_fit":0.90])
}
for dark in [false,true]{
 let w=1800,h=1500,c=canvas(w,h)
 c.setFillColor((dark ? NSColor(red:0.12,green:0.16,blue:0.16,alpha:1):NSColor(red:0.994,green:0.981,blue:0.953,alpha:1)).cgColor);c.fill(CGRect(x:0,y:0,width:w,height:h))
 text("敦煌善行與修學",c,48,22,42,dark)
 text("第一套・24 個不同內容・App 透明貼紙初稿",c,50,82,23,dark)
 text("朱砂 × 石青 × 石綠 × 土黃　｜　A 原畫動作改編 7 張　B 故事／場景延伸 4 張　C 意象草案 13 張",c,50,123,18,dark)
 for(i,im) in images.enumerated(){let x=CGFloat(i%6)*290+30,y=CGFloat(i/6)*310+178;c.draw(im,in:CGRect(x:x+18,y:CGFloat(h)-y-248,width:248,height:248));let item=items[i];text(String(format:"%02d",i+1)+"  "+(item["name"] as! String)+"   "+(item["source_level"] as! String),c,x+65,y+254,23,dark)}
 text("AI 生成設計稿・A/B/C 的依據與改動見 sources.json・不是敦煌研究院或敦煌畫院的官方產品",c,50,1434,17,dark)
 try save(c,"preview/\(dark ? "overview-dark":"overview").png")
}
for dark in [false,true]{
 let w=1536,h=1260,c=canvas(w,h)
 c.setFillColor((dark ? NSColor(red:0.12,green:0.16,blue:0.16,alpha:1):NSColor.white).cgColor);c.fill(CGRect(x:0,y:0,width:w,height:h))
 text("小尺寸評看：每格由左至右 23 / 46 / 92 px",c,32,16,26,dark)
 text("保留實際像素大小；抽象題材需配合選擇器名稱辨認。",c,33,61,18,dark)
 for(i,im) in images.enumerated(){let x=CGFloat(i%3)*504+20,y=CGFloat(i/3)*138+110;text(String(format:"%02d",i+1)+" "+(items[i]["name"] as! String),c,x,y+34,18,dark);for(j,e) in [CGFloat(23),46,92].enumerated(){c.draw(im,in:CGRect(x:x+130+CGFloat(j)*111,y:CGFloat(h)-y-e,width:e,height:e))}}
 text("這是獨立素材評看，尚未作 App 裝置內的月曆實測。",c,32,1221,16,dark)
 try save(c,"preview/\(dark ? "size-check-dark":"size-check").png")
}
try JSONSerialization.data(withJSONObject:checks,options:[.prettyPrinted,.sortedKeys]).write(to:root.appendingPathComponent("export-checks.json"))
print("Prepared 24 pairs of transparent PNGs and 4 review sheets.")
