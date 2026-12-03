(function(root,factory){
  if(typeof module==='object'&&module.exports)module.exports=factory();
  else root.DocumentImport=factory();
})(globalThis,function(){
  'use strict';
  // Turns a PDF or Word document into page images the board can hold. The
  // reader libraries in vendor/ load on first use, so the board starts as fast
  // as before, and everything runs on this device.
  const MAX_PAGES=20, MAX_BYTES=50*1024*1024;
  // Rendered width of one page in pixels. Pages are stored inside the board,
  // so this trades sharpness against how many pages a device can keep.
  const PAGE_PIXELS=1100;
  const SHEET={width:794,height:1123,margin:64};

  function kind(file){
    const name=String(file?.name||'').toLowerCase(), type=String(file?.type||'').toLowerCase();
    if(type==='application/pdf'||name.endsWith('.pdf'))return 'pdf';
    if(type==='application/vnd.openxmlformats-officedocument.wordprocessingml.document'||name.endsWith('.docx'))return 'word';
    if(type==='application/msword'||name.endsWith('.doc'))return 'old-word';
    return null;
  }

  // Clamp a requested page range to the document and to one import's limit.
  function pageRange(from,to,count,max=MAX_PAGES){
    const whole=value=>Number.isFinite(Number(value))?Math.floor(Number(value)):NaN;
    let first=whole(from), last=whole(to);
    if(Number.isNaN(first))first=1;
    if(Number.isNaN(last))last=count;
    first=Math.min(Math.max(1,first),count);
    last=Math.min(Math.max(first,last),count,first+max-1);
    return {first,last};
  }

  // Split a tall column into page slices without cutting through a block.
  // blocks are {top,bottom} in column pixels; a block taller than a page is cut.
  function pageBreaks(blocks,total,pageHeight){
    const slices=[];
    let start=0;
    while(start<total&&slices.length<1000){
      let cut=start+pageHeight;
      if(cut>=total){slices.push([start,total]);break;}
      for(let moved=true;moved;){
        moved=false;
        for(const block of blocks){
          if(block.top<cut&&block.bottom>cut&&block.top>start){cut=block.top;moved=true;}
        }
      }
      slices.push([start,cut]);
      start=cut;
    }
    return slices;
  }

  // Stack pages downwards from a top-centre point, all at the same width.
  function layout(pages,centerX,top,width=640,gap=24){
    let y=top;
    return pages.map(page=>{
      const h=width*page.height/page.width, place={x:centerX-width/2,y,w:width,h};
      y+=h+gap;
      return place;
    });
  }

  // Errors with a message written for the person using the board.
  function problem(message){const error=new Error(message);error.friendly=true;return error;}
  const pause=()=>new Promise(resolve=>setTimeout(resolve));

  const scripts=new Map();
  function loadScript(src){
    if(!scripts.has(src))scripts.set(src,new Promise((resolve,reject)=>{
      const script=document.createElement('script');
      script.src=src;
      script.onload=resolve;
      script.onerror=()=>{scripts.delete(src);reject(problem('A document reader is missing from this copy of Rillboard. Install it again.'));};
      document.head.appendChild(script);
    }));
    return scripts.get(src);
  }

  function encode(canvas){
    // WebP keeps a page of text several times smaller than JPEG or PNG.
    const webp=canvas.toDataURL('image/webp',.82);
    const src=webp.startsWith('data:image/webp')?webp:canvas.toDataURL('image/jpeg',.85);
    return {src,width:canvas.width,height:canvas.height};
  }
  function blankPage(width,height){
    const canvas=document.createElement('canvas');
    canvas.width=Math.max(1,Math.round(width));
    canvas.height=Math.max(1,Math.round(height));
    const context=canvas.getContext('2d');
    context.fillStyle='#ffffff';
    context.fillRect(0,0,canvas.width,canvas.height);
    return {canvas,context};
  }

  async function openPdf(buffer){
    // The worker script runs on this page: browsers refuse to start a worker
    // from a file: address, which is how the Linux and Windows apps are opened.
    await loadScript('vendor/pdf.min.js');
    await loadScript('vendor/pdf.worker.min.js');
    try{
      // isEvalSupported must stay false: this pdf.js release builds font code
      // with eval otherwise, which a crafted PDF can abuse (CVE-2024-4367).
      const pdf=await globalThis.pdfjsLib.getDocument({data:new Uint8Array(buffer),isEvalSupported:false,useSystemFonts:true,enableXfa:false,stopAtErrors:false}).promise;
      return {
        count:pdf.numPages,
        async pages(first,last,progress=()=>{}){
          const out=[];
          for(let number=first;number<=last;number++){
            progress(number-first+1,last-first+1);
            await pause();
            const page=await pdf.getPage(number), base=page.getViewport({scale:1});
            const viewport=page.getViewport({scale:Math.min(3,PAGE_PIXELS/base.width,2200/base.height)});
            const {canvas,context}=blankPage(viewport.width,viewport.height);
            await page.render({canvasContext:context,viewport}).promise;
            out.push(encode(canvas));
            page.cleanup();
            canvas.width=canvas.height=0;
          }
          return out;
        },
        close(){return pdf.destroy();}
      };
    }catch(error){
      if(error?.name==='PasswordException')throw problem('This PDF is locked with a password. Remove the password, then import it again.');
      if(error?.name==='InvalidPDFException')throw problem('This file is not a readable PDF.');
      throw error;
    }
  }

  const ALLOWED=new Set(['p','h1','h2','h3','h4','h5','h6','ul','ol','li','strong','b','em','i','u','s','sup','sub','br','table','thead','tbody','tr','td','th','img','a','blockquote','pre','code','span','div','hr']);
  const XHTML='http://www.w3.org/1999/xhtml';
  // Rebuild the converted document from an allow-list, so nothing from the
  // file can run or load from the network while it is drawn.
  function cleanCopy(node,doc){
    if(node.nodeType===3)return doc.createTextNode(node.nodeValue);
    if(node.nodeType!==1)return null;
    const tag=node.localName;
    const copy=ALLOWED.has(tag)?doc.createElementNS(XHTML,tag==='a'?'span':tag):doc.createDocumentFragment();
    if(['script','style','iframe','object','embed','svg','math','link','meta'].includes(tag))return null;
    if(tag==='img'){
      const src=node.getAttribute('src')||'';
      if(!/^data:image\/(png|jpeg|gif|webp|bmp);base64,[A-Za-z0-9+/=\s]+$/.test(src))return null;
      copy.setAttribute('src',src);
    }
    if(tag==='a')copy.setAttribute('class','link');
    if(tag==='td'||tag==='th')for(const name of ['colspan','rowspan']){
      const value=node.getAttribute(name);
      if(/^\d{1,3}$/.test(value||''))copy.setAttribute(name,value);
    }
    for(const child of node.childNodes){const kept=cleanCopy(child,doc);if(kept)copy.appendChild(kept);}
    return copy;
  }

  const WORD_STYLE=`.sheet{box-sizing:border-box;width:${SHEET.width}px;padding:0 ${SHEET.margin+8}px;background:#fff;color:#1e1e1e;font:16px/1.5 Arial,Helvetica,'Liberation Sans',sans-serif;overflow-wrap:break-word}
.sheet *{box-sizing:border-box}.sheet p{margin:0 0 12px}.sheet h1{font-size:30px;line-height:1.25;margin:22px 0 12px}.sheet h2{font-size:24px;line-height:1.3;margin:20px 0 10px}.sheet h3{font-size:20px;margin:18px 0 8px}.sheet h4,.sheet h5,.sheet h6{font-size:16px;margin:16px 0 8px}
.sheet>:first-child{margin-top:0}.sheet ul,.sheet ol{margin:0 0 12px;padding-left:28px}.sheet li{margin:0 0 4px}.sheet img{max-width:100%;height:auto}.sheet table{border-collapse:collapse;width:100%;margin:0 0 12px}.sheet td,.sheet th{border:1px solid #868e96;padding:6px 8px;vertical-align:top;text-align:left}
.sheet .link{color:#1971c2;text-decoration:underline}.sheet pre{white-space:pre-wrap;font:14px/1.45 monospace}.sheet blockquote{margin:0 0 12px;padding-left:14px;border-left:3px solid #ced4da}`;

  async function wordPages(buffer,max=MAX_PAGES,progress=()=>{}){
    await loadScript('vendor/mammoth.browser.min.js');
    let html;
    try{html=(await globalThis.mammoth.convertToHtml({arrayBuffer:buffer})).value;}
    catch{throw problem('This file is not a readable Word document. Save it as .docx or PDF, then import it again.');}
    const parsed=new DOMParser().parseFromString('<!doctype html><body>'+html,'text/html');
    const sheet=document.createElementNS(XHTML,'div');
    sheet.setAttribute('class','sheet');
    for(const child of parsed.body.childNodes){const kept=cleanCopy(child,document);if(kept)sheet.appendChild(kept);}
    if(!sheet.textContent.trim()&&!sheet.querySelector('img'))throw problem('This Word document has no text or pictures to import.');
    const style=document.createElementNS(XHTML,'style');
    style.textContent=WORD_STYLE;
    // Measure inside a shadow root so the board's own styles cannot change the
    // layout: the picture drawn below does not see them either.
    const host=document.createElement('div');
    host.style.cssText=`all:initial;position:fixed;left:-20000px;top:0;width:${SHEET.width}px;visibility:hidden;pointer-events:none`;
    const shadow=host.attachShadow({mode:'closed'});
    shadow.append(style,sheet);
    document.body.appendChild(host);
    try{
      await Promise.all([...sheet.querySelectorAll('img')].map(image=>image.decode().catch(()=>image.remove())));
      const origin=sheet.getBoundingClientRect().top;
      // Fix picture sizes so the drawn copy matches what was measured.
      for(const image of sheet.querySelectorAll('img')){const box=image.getBoundingClientRect();image.setAttribute('width',Math.round(box.width));image.setAttribute('height',Math.round(box.height));}
      const total=Math.ceil(sheet.getBoundingClientRect().height);
      // A heading reaches into the block after it, so it never ends a page alone.
      const blocks=[...sheet.querySelectorAll('p,h1,h2,h3,h4,h5,h6,li,tr,img,pre,hr')].map(node=>{
        const box=node.getBoundingClientRect(), next=/^h\d$/.test(node.localName)&&node.nextElementSibling?.getBoundingClientRect();
        return {top:Math.floor(box.top-origin),bottom:Math.ceil((next?next.top+Math.min(next.height,56):box.bottom)-origin)};
      });
      const body=SHEET.height-2*SHEET.margin, slices=pageBreaks(blocks,total,body);
      const svg=`<svg xmlns="http://www.w3.org/2000/svg" width="${SHEET.width}" height="${total}"><foreignObject width="100%" height="100%"><div xmlns="${XHTML}">${new XMLSerializer().serializeToString(style)}${new XMLSerializer().serializeToString(sheet)}</div></foreignObject></svg>`;
      const picture=new Image();
      picture.src='data:image/svg+xml;charset=utf-8,'+encodeURIComponent(svg);
      await picture.decode();
      const scale=PAGE_PIXELS/SHEET.width, out=[];
      for(const [index,[start,end]] of slices.slice(0,max).entries()){
        progress(index+1,Math.min(slices.length,max));
        await pause();
        // Full sheets, except a last page that is cut to its text.
        const height=index===slices.length-1?end-start+2*SHEET.margin:SHEET.height;
        const {canvas,context}=blankPage(SHEET.width*scale,height*scale);
        context.drawImage(picture,0,start,SHEET.width,end-start,0,SHEET.margin*scale,SHEET.width*scale,(end-start)*scale);
        out.push(encode(canvas));
        canvas.width=canvas.height=0;
      }
      return {pages:out,count:slices.length};
    }catch(error){
      if(error?.name==='SecurityError'||error?.name==='EncodingError')throw problem('This browser cannot draw Word documents. Save the document as PDF, then import it.');
      throw error;
    }finally{host.remove();}
  }

  return {MAX_PAGES,MAX_BYTES,kind,pageRange,pageBreaks,layout,openPdf,wordPages};
});
