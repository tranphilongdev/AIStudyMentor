import {readFileSync} from 'node:fs';
import {createServer} from 'node:http';
import {createServer as createSecureServer} from 'node:https';
import {createRequire} from 'node:module';
import {createChatEngine,ChatError} from './chat-core.mjs';
import {createChatHandler} from './http-handler.mjs';
import {loadAiConfig} from './ai-config.mjs';
import {createAiProvider} from './ai-provider.mjs';
const require=createRequire(import.meta.url);
const {initializeApp}=require('firebase-admin/app'),{getAuth}=require('firebase-admin/auth');
const publicConfig=JSON.parse(readFileSync(new URL('../app/google-services.json',import.meta.url),'utf8'));
const projectId=publicConfig.project_info.project_id;
if(process.env.FIREBASE_AUTH_EMULATOR_HOST||process.env.FIRESTORE_EMULATOR_HOST)throw new Error('Server chat này chỉ xác thực Firebase cloud; bỏ các biến emulator trước khi chạy.');
initializeApp({projectId});
const config=loadAiConfig();
const {provider,model}=config;
const engine=createChatEngine({
 verify:async token=>{try{return (await getAuth().verifyIdToken(token)).uid;}catch{throw new ChatError(401,'UNAUTHENTICATED','Phiên Firebase đã hết hạn hoặc không hợp lệ. Hãy đăng nhập lại.');}},
 profile:async(uid,token)=>{
  const r=await fetch(`https://firestore.googleapis.com/v1/projects/${projectId}/databases/(default)/documents/users/${encodeURIComponent(uid)}`,{headers:{Authorization:`Bearer ${token}`},signal:AbortSignal.timeout(12000)});
  if(!r.ok)throw new ChatError(403,'PROFILE_UNAVAILABLE','Chưa đọc được hồ sơ Firebase cloud. Hãy đăng nhập và hoàn tất hồ sơ.');
  const fields=(await r.json()).fields;
  if(fields?.onboardingCompleted?.booleanValue!==true)throw new ChatError(403,'PROFILE_REQUIRED','Hãy hoàn tất hồ sơ học tập trước khi chat.');
  return {educationLevel:fields.educationLevel?.stringValue,explanationStyle:fields.explanationStyle?.stringValue};
 },
 provider:createAiProvider(config)
});
const handler=createChatHandler(engine,{ok:true,service:'AI Study Mentor local server',projectId,provider,model,configured:!!config.key});
const host=process.env.MENTOR_AI_HOST||'127.0.0.1',port=Number(process.env.MENTOR_AI_PORT||8787);
const tls=process.env.MENTOR_TLS_CERT&&process.env.MENTOR_TLS_KEY;
if(!['127.0.0.1','localhost','::1'].includes(host)&&!tls)throw new Error('Chỉ mở LAN khi có HTTPS (MENTOR_TLS_CERT và MENTOR_TLS_KEY). Hoặc dùng adb reverse qua USB.');
const server=tls?createSecureServer({cert:readFileSync(process.env.MENTOR_TLS_CERT),key:readFileSync(process.env.MENTOR_TLS_KEY)},handler):createServer(handler);
server.requestTimeout=115000;server.headersTimeout=15000;
server.listen(port,host,()=>console.log(JSON.stringify({service:'AI Study Mentor',projectId,provider,model,configured:!!config.key,url:`${tls?'https':'http'}://${host}:${port}`,firebaseBillingRequired:false})));
server.on('error',e=>{console.error(JSON.stringify({error:e.code??'SERVER_ERROR',message:'Không khởi động được server AI. Kiểm tra cổng đang dùng.'}));process.exitCode=1;});

