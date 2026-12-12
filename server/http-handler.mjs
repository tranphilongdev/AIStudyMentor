import {ChatError,safeError} from './chat-core.mjs';
const send=(res,status,data)=>{res.writeHead(status,{'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store'});res.end(JSON.stringify(data));};
export function createChatHandler(engine,health){return async(req,res)=>{
 if(req.url==='/health'&&req.method==='GET')return send(res,200,health);
 if(req.url!=='/v1/chat'||req.method!=='POST')return send(res,404,{error:{code:'NOT_FOUND',message:'Không tìm thấy endpoint.'}});
 try{
  const token=/^Bearer (\S+)$/.exec(req.headers.authorization??'')?.[1];if(!token)throw new ChatError(401,'UNAUTHENTICATED','Vui lòng đăng nhập Firebase.');
  if(!req.headers['content-type']?.startsWith('application/json'))throw new ChatError(415,'INVALID_TYPE','Chỉ nhận JSON.');
  const chunks=[];let size=0;for await(const chunk of req){size+=chunk.length;if(size>12*1024*1024)throw new ChatError(413,'TOO_LARGE','Ảnh hoặc nội dung quá lớn. Hãy chọn ảnh nhỏ hơn.');chunks.push(chunk);}
  let input;try{input=JSON.parse(Buffer.concat(chunks).toString('utf8'));}catch{throw new ChatError(400,'INVALID_JSON','Nội dung gửi chưa hợp lệ.');}
  send(res,200,await engine(token,input));
 }catch(e){const error=safeError(e);if(!res.destroyed)send(res,error.status,{error:{code:error.code,message:error.message}});}
};}
