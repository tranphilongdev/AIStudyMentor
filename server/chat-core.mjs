import {createRequire} from 'node:module';
import {createHash} from 'node:crypto';
const require=createRequire(import.meta.url);
const {z}=require('zod');
const image=z.object({mime:z.enum(['image/jpeg','image/png','image/webp']),base64:z.string().min(4).max(5592408)}).strict();
const message=z.object({role:z.enum(['user','assistant']),text:z.string().max(8000),image:image.optional()}).strict();
export const chatSchema=z.object({requestId:z.string().uuid(),conversationId:z.string().uuid(),messages:z.array(message).min(1).max(13)}).strict().superRefine((v,c)=>{
 const last=v.messages.at(-1);
 if(last.role!=='user'||(!last.text.trim()&&!last.image))c.addIssue({code:'custom',message:'Missing user question'});
 if(v.messages.reduce((n,m)=>n+m.text.length,0)>32000)c.addIssue({code:'custom',message:'Context too long'});
 if(v.messages.filter(m=>m.image).length>2)c.addIssue({code:'custom',message:'Too many images'});
 for(const m of v.messages){
  if(m.image){
   const raw=Buffer.from(m.image.base64,'base64'),s=m.image.base64;
   const validBase64=/^[A-Za-z0-9+/]+={0,2}$/.test(s)&&s.length%4===0&&raw.length>0&&raw.length<=4*1024*1024;
   const validType=m.image.mime==='image/jpeg'?raw.length>3&&raw.subarray(0,3).toString('hex')==='ffd8ff':m.image.mime==='image/png'?raw.length>=24&&raw.subarray(0,8).toString('hex')==='89504e470d0a1a0a':raw.length>=16&&raw.toString('ascii',0,4)==='RIFF'&&raw.toString('ascii',8,12)==='WEBP';
   if(m.role!=='user'||!validBase64||!validType)c.addIssue({code:'custom',message:'Invalid image'});
  }
 }
});
export class ChatError extends Error{constructor(status,code,message){super(message);this.status=status;this.code=code;}}
export function safeError(e){
 if(e instanceof ChatError)return {status:e.status,code:e.code,message:e.message};
 const code=e?.code??e?.error?.code;
 if(['credit_balance_exhausted','insufficient_quota'].includes(code)||e?.type==='insufficient_quota')return {status:503,code:'AI_BUDGET_EXHAUSTED',message:'Tài khoản API AI đã hết số dư. Cần bổ sung số dư API trên server để chat hoạt động.'};
 if(e?.status===429)return {status:429,code:'AI_RATE_LIMIT',message:'AI đang nhận quá nhiều yêu cầu. Hãy chờ một lúc rồi gửi lại.'};
 if(e?.status===401)return {status:503,code:'AI_KEY_INVALID',message:'Khóa AI trên server chưa hợp lệ. Kiểm tra cấu hình server.'};
 if(e?.name==='APIConnectionTimeoutError'||e?.name==='TimeoutError')return {status:504,code:'AI_TIMEOUT',message:'AI chưa trả lời kịp. Không gửi lại tự động để tránh tính phí trùng.'};
 return {status:502,code:'AI_UNAVAILABLE',message:'Chưa nhận được phản hồi AI. Kiểm tra server và thử lại.'};
}
export function responseInput(messages){return messages.map(m=>m.role==='assistant'?{role:'assistant',content:m.text}:{role:'user',content:[...(m.text?[{type:'input_text',text:m.text}]:[]),...(m.image?[{type:'input_image',image_url:`data:${m.image.mime};base64,${m.image.base64}`,detail:'auto'}]:[])]});}
export function createChatEngine({verify,profile,provider,now=Date.now}){
 const requests=new Map(),rates=new Map();let active=0;
 return async(token,input)=>{
  const uid=await verify(token);const parsed=chatSchema.safeParse(input);
  if(!parsed.success)throw new ChatError(400,'INVALID_MESSAGE','Câu hỏi/ảnh không hợp lệ, ảnh quá 4 MB hoặc cuộc trò chuyện quá dài.');
  const data=parsed.data,key=`${uid}:${data.requestId}`,hash=createHash('sha256').update(JSON.stringify(data)).digest('hex');
  for(const [k,v] of requests)if(v.expires<now()&&!v.pending)requests.delete(k);
  for(const [k,v] of rates)if(v.at<now()-60000)rates.delete(k);
  const old=requests.get(key);
  if(old){if(old.hash!==hash)throw new ChatError(409,'REQUEST_CONFLICT','Mã gửi lại không khớp nội dung cũ.');return old.promise;}
  if(requests.size>=500||active>=3)throw new ChatError(429,'SERVER_BUSY','Server đang bận. Hãy thử lại sau.');
  const rate=rates.get(uid)??{at:now(),count:0};if(rate.count>=6)throw new ChatError(429,'TOO_MANY_REQUESTS','Tối đa 6 câu hỏi mỗi phút. Hãy chờ một lúc.');rate.count++;rates.set(uid,rate);
  const entry={hash,pending:true,expires:now()+30*60000};active++;
  entry.promise=(async()=>{try{const p=await profile(uid,token);return await provider(data,p);}catch(e){if(['AI_BUDGET_EXHAUSTED','AI_RATE_LIMIT','AI_KEY_INVALID'].includes(safeError(e).code)||(e instanceof ChatError&&e.status===403))requests.delete(key);throw e;}finally{entry.pending=false;active--;}})();
  // Retain success AND failure for a retry; never call a billable provider twice for one ID.
  requests.set(key,entry);return entry.promise;
 };
}
