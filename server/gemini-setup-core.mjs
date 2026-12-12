import {readFileSync,lstatSync,writeFileSync,renameSync,unlinkSync} from 'node:fs';
import {randomUUID} from 'node:crypto';
import path from 'node:path';
import {DEFAULT_GEMINI_MODEL} from './ai-config.mjs';

function upsert(text,name,value){
 const pattern=new RegExp(`^\\s*(?:export\\s+)?${name}\\s*=`);let replaced=false;
 const lines=text.split(/\r?\n/).filter(line=>{if(!pattern.test(line))return true;if(replaced)return false;replaced=true;return true;}).map(line=>pattern.test(line)?`${name}=${value}`:line);
 if(!replaced)lines.push(`${name}=${value}`);
 return lines.join('\n').replace(/\n*$/,'\n');
}
export function saveGeminiConfig(file,key){
 if(typeof key!=='string'||key.length<20||key.length>4096||/\s|[\x00-\x1f\x7f]/.test(key))throw new Error('INVALID_KEY');
 let current='';try{const stat=lstatSync(file);if(!stat.isFile()||stat.isSymbolicLink()||stat.nlink!==1)throw new Error('UNSAFE_TARGET');current=readFileSync(file,'utf8');}catch(e){if(e.code!=='ENOENT')throw e;}
 const updated=upsert(upsert(upsert(current,'GEMINI_API_KEY',key),'MENTOR_AI_PROVIDER','gemini'),'GEMINI_MODEL',DEFAULT_GEMINI_MODEL);
 const temporary=path.join(path.dirname(file),`.gemini-setup-${randomUUID()}.tmp`);
 try{writeFileSync(temporary,updated,{flag:'wx',mode:0o600});renameSync(temporary,file);}finally{try{unlinkSync(temporary);}catch{}}
}
const escape=value=>value.replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
export function createGeminiSetupHandler({file,token,origin}){
 let saved=false;
 const route=`/setup/${token}`;
 // no-referrer turns a normal HTML form POST's Origin into "null" in browsers.
 // Keep same-origin form validation working while withholding referrers externally.
 const headers={'Content-Type':'text/html; charset=utf-8','Cache-Control':'no-store','Referrer-Policy':'same-origin','X-Content-Type-Options':'nosniff','Content-Security-Policy':"default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'"};
 const page=body=>`<!doctype html><html lang="vi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Kết nối Gemini · AI Study Mentor</title><style>body{margin:0;background:#f4f8f7;color:#162f2b;font:17px/1.6 system-ui,sans-serif}main{max-width:640px;margin:60px auto;padding:36px;background:white;border:1px solid #dce7e3;border-radius:20px}h1{font-size:29px;line-height:1.25}a{color:#126b5a}label{display:block;font-weight:600;margin:24px 0 8px}input{box-sizing:border-box;width:100%;padding:14px;border:1px solid #9cb8ae;border-radius:10px;font:inherit}button{margin-top:20px;border:0;border-radius:10px;padding:14px 24px;background:#126b5a;color:white;font:inherit;font-weight:600;cursor:pointer}small{display:block;color:#52685e;overflow-wrap:anywhere}li{margin-bottom:12px}</style><main>${body}</main></html>`;
 const send=(res,status,body)=>{res.writeHead(status,headers);res.end(page(body));};
 return async(req,res)=>{
  if(req.headers.host!==new URL(origin).host){res.writeHead(403);res.end();return;}
  if(req.url!==route){res.writeHead(404);res.end();return;}
  if(req.method==='GET')return send(res,200,saved?'<h1>Đã lưu khóa Gemini</h1><p>Quay lại Codex và nhắn <strong>đã lưu khóa Gemini</strong> để mình kiểm thử chat và đọc ảnh thật.</p>':`<small>AI STUDY MENTOR · THIẾT LẬP TRÊN MÁY NÀY</small><h1>Kết nối Gemini để chat và đọc ảnh</h1><ol><li>Mở <a href="https://aistudio.google.com/apikey" target="_blank" rel="noopener noreferrer">Google AI Studio</a>, đăng nhập và tạo khóa API cho dự án có hạn mức miễn phí.</li><li>Sao chép khóa rồi dán vào ô bên dưới. Không dán khóa vào chat.</li><li>Chọn <strong>Lưu khóa Gemini</strong>, rồi quay lại Codex nhắn đã xong.</li></ol><form method="post" action="${route}"><input type="hidden" name="csrf" value="${token}"><label for="key">Khóa Gemini API</label><input id="key" name="apiKey" type="password" autocomplete="new-password" spellcheck="false" minlength="20" maxlength="4096" required><small>Khóa chỉ lưu trong tệp cấu hình máy chủ:</small><small>${escape(file)}</small><button type="submit">Lưu khóa Gemini</button></form><p><small>Gói miễn phí có hạn mức theo tài khoản/dự án. Không cần bật Billing cho bước cấu hình này.</small></p>`);
  if(req.method!=='POST'||req.headers.origin!==origin||!req.headers['content-type']?.startsWith('application/x-www-form-urlencoded'))return send(res,403,`<h1>Hãy tải lại trang thiết lập</h1><p>Trình duyệt chưa xác nhận được phiên lưu khóa. Chọn <a href="${route}">tải lại trang</a>, rồi dán khóa và lưu lại.</p>`);
  try{
   const chunks=[];let size=0;for await(const chunk of req){size+=chunk.length;if(size>8192)return send(res,413,'<h1>Dữ liệu quá dài</h1>');chunks.push(chunk);}
   const form=new URLSearchParams(Buffer.concat(chunks).toString('utf8'));
   if(form.get('csrf')!==token||form.getAll('apiKey').length!==1)return send(res,403,`<h1>Phiên thiết lập chưa hợp lệ</h1><p>Chọn <a href="${route}">tải lại trang</a> để mở lại biểu mẫu.</p>`);
   if(saved)return send(res,409,'<h1>Khóa đã được lưu</h1><p>Quay lại Codex để tiếp tục.</p>');
   saveGeminiConfig(file,form.get('apiKey').trim());saved=true;
   return send(res,200,'<h1>Đã lưu khóa Gemini</h1><p>Quay lại Codex và nhắn <strong>đã lưu khóa Gemini</strong> để mình kiểm thử chat và đọc ảnh thật.</p>');
  }catch{return send(res,400,'<h1>Chưa lưu được khóa</h1><p>Hãy kiểm tra khóa vừa sao chép và quyền ghi tệp cấu hình. Khóa không được hiển thị lại.</p>');}
 };
}
