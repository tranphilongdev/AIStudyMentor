import { initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore, FieldValue, AggregateField } from 'firebase-admin/firestore';
import { getStorage } from 'firebase-admin/storage';
import { getMessaging } from 'firebase-admin/messaging';
import { onCall, HttpsError, CallableRequest } from 'firebase-functions/v2/https';
import { onDocumentCreated } from 'firebase-functions/v2/firestore';
import { defineSecret, defineString } from 'firebase-functions/params';
import { setGlobalOptions } from 'firebase-functions/v2';
import { z } from 'zod';
import { randomUUID } from 'node:crypto';
import { canReserve, dayPeriod, fingerprint, fold, profileSchema, requestSchema, subjects, normalizedError, learningRewards, accuracy } from './core.js';
import { solve, generateQuiz } from './provider.js';

initializeApp();
const db=getFirestore();
const OPENAI_API_KEY=defineSecret('OPENAI_API_KEY');
const MODEL=defineString('OPENAI_MODEL',{default:'gpt-5.4-mini'});
const region=process.env.FUNCTIONS_REGION||'us-central1'; // Local emulator default; verify region before any cloud deployment.
setGlobalOptions({region,maxInstances:3});
const options={cors:true,timeoutSeconds:30};
const uidOf=(r:CallableRequest)=>{if(!r.auth)throw new HttpsError('unauthenticated','Vui lòng đăng nhập.');return r.auth.uid;};
function parse<S extends z.ZodTypeAny>(schema:S,input:unknown):z.output<S>{const v=schema.safeParse(input);if(!v.success)throw new HttpsError('invalid-argument','Dữ liệu không hợp lệ.');return v.data;}
const idSchema=z.string().uuid();
async function active(uid:string){const a=await db.doc(`accounts/${uid}`).get();if(a.data()?.status!=='active')throw new HttpsError('permission-denied','Tài khoản chưa được kích hoạt hoặc đã bị khóa.');return a;}
async function admin(r:CallableRequest){const uid=uidOf(r);const grant=await db.doc(`adminGrants/${uid}`).get();if(r.auth?.token.admin!==true||grant.data()?.active!==true)throw new HttpsError('permission-denied','Bạn không có quyền quản trị.');return uid;}
const inc=FieldValue.increment;
function providerCode(e:unknown){const value=e as {code?:unknown;type?:unknown};const code=String(value?.code??'');return ['credit_balance_exhausted','insufficient_quota','rate_limit_exceeded','invalid_api_key','model_not_found'].includes(code)?code:value?.type==='insufficient_quota'?'insufficient_quota':'provider_error';}
function errorMessage(e:unknown){if(e instanceof HttpsError)return e.message;const code=providerCode(e);if(['credit_balance_exhausted','insufficient_quota'].includes(code))return 'Dịch vụ AI tạm hết ngân sách API. Vui lòng liên hệ đội vận hành; lượt hỏi chưa thành công được hoàn lại.';if(code==='rate_limit_exceeded')return 'Dịch vụ AI đang nhận quá nhiều yêu cầu. Hãy thử lại sau.';return normalizedError(e instanceof Error?e.message:'');}

export const ensureProfile=onCall(options,async r=>{
  const uid=uidOf(r);const authUser=await getAuth().getUser(uid);const now=Date.now();
  await db.runTransaction(async tx=>{const ref=db.doc(`users/${uid}`),account=db.doc(`accounts/${uid}`);const [u,a]=await Promise.all([tx.get(ref),tx.get(account)]);if(!u.exists){tx.create(ref,{displayName:authUser.displayName||'Bạn học',educationLevel:'HIGH_SCHOOL',explanationStyle:'STEP_BY_STEP',subjects:[],onboardingCompleted:false,createdAt:now});}if(!a.exists){tx.create(account,{status:'active',dailyLimit:null,createdAt:now,lastActiveAt:null,version:1});tx.create(db.doc(`userDirectory/${uid}`),{uid,email:authUser.email??'',displayName:authUser.displayName||'Bạn học',nameKey:fold(authUser.displayName||'Bạn học'),emailKey:fold(authUser.email??''),status:'active',dailyLimit:null,createdAt:now,lastActiveAt:null});}});
  await active(uid);return (await db.doc(`users/${uid}`).get()).data();
});
export const updateProfile=onCall(options,async r=>{const uid=uidOf(r);await active(uid);const value=parse(profileSchema,r.data);await db.runTransaction(async tx=>{const a=await tx.get(db.doc(`accounts/${uid}`));if(a.data()?.status!=='active')throw new HttpsError('permission-denied','Tài khoản đã bị khóa.');tx.set(db.doc(`users/${uid}`),value,{merge:true});tx.update(db.doc(`userDirectory/${uid}`),{displayName:value.displayName,nameKey:fold(value.displayName)});});return value;});

async function inspectImage(uid:string,path:string,requestId:string){
  if(!path.startsWith(`private/${uid}/questions/${requestId}/`)||path.split('/').length!==5)throw new HttpsError('permission-denied','Ảnh không thuộc yêu cầu của bạn.');
  const file=getStorage().bucket().file(path);const [meta]=await file.getMetadata();
  if(Number(meta.size)>4*1024*1024||!['image/jpeg','image/png','image/webp'].includes(meta.contentType??''))throw new HttpsError('invalid-argument','Ảnh không hợp lệ hoặc vượt 4 MB.');
  const [bytes]=await file.download();const hex=bytes.subarray(0,12).toString('hex');
  const valid=meta.contentType==='image/jpeg'?hex.startsWith('ffd8ff'):meta.contentType==='image/png'?hex.startsWith('89504e470d0a1a0a'):bytes.toString('ascii',0,4)==='RIFF'&&bytes.toString('ascii',8,12)==='WEBP';
  if(!valid)throw new HttpsError('invalid-argument','Định dạng ảnh không khớp nội dung.');
  return {bytes,type:meta.contentType!,digest:fingerprint(bytes.toString('base64')),generation:meta.generation};
}
async function accept(uid:string,id:string,payload:Record<string,unknown>){
  const hash=fingerprint(payload);const ref=db.doc(`users/${uid}/requests/${id}`);const now=Date.now();
  await db.runTransaction(async tx=>{
    const account=db.doc(`accounts/${uid}`),profile=db.doc(`users/${uid}`);const [old,a,p]=await Promise.all([tx.get(ref),tx.get(account),tx.get(profile)]);
    if(a.data()?.status!=='active')throw new HttpsError('permission-denied','Tài khoản đã bị khóa.');
    if(old.exists){if(old.data()?.payloadHash!==hash)throw new HttpsError('already-exists','Mã yêu cầu đã được dùng cho nội dung khác.');return;}
    if(!p.data()?.onboardingCompleted)throw new HttpsError('failed-precondition','Hãy hoàn thành hồ sơ học tập.');
    if(now-(a.data()?.lastSubmitAt??0)<2000)throw new HttpsError('resource-exhausted','Bạn đang gửi quá nhanh.');
    tx.create(ref,{...payload,payloadHash:hash,status:'pending',createdAt:now,updatedAt:now,profile:p.data(),model:MODEL.value(),promptVersion:'mentor-v1',schemaVersion:1});
    tx.update(account,{lastSubmitAt:now});tx.set(db.doc(`metrics/${dayPeriod().id}`),{submissions:inc(1)},{merge:true});
  });return {requestId:id,status:(await ref.get()).data()?.status};
}
export const submitQuestion=onCall(options,async r=>{
  const uid=uidOf(r);await active(uid);const v=parse(requestSchema,r.data);
  let parent='';if(v.parentId){const p=await db.doc(`users/${uid}/questions/${v.parentId}`).get();if(!p.exists)throw new HttpsError('not-found','Không tìm thấy câu hỏi gốc.');parent=JSON.stringify({text:p.data()?.text,answer:p.data()?.solution?.answer}).slice(0,12000);}
  const image=v.imagePath?await inspectImage(uid,v.imagePath,v.requestId):null;
  return accept(uid,v.requestId,{kind:'answer',text:v.text,imagePath:v.imagePath,imageDigest:image?.digest??null,imageGeneration:image?.generation??null,subjectHint:v.subjectHint,parentId:v.parentId,parent,mode:v.mode});
});
export const createQuiz=onCall(options,async r=>{const uid=uidOf(r);await active(uid);const v=parse(z.object({requestId:idSchema,subject:z.enum(subjects)}).strict(),r.data);return accept(uid,v.requestId,{kind:'quiz',subject:v.subject});});

type WorkerProvider={
  solve:(...args:Parameters<typeof solve> extends [string,...infer Rest]?Rest:never)=>ReturnType<typeof solve>;
  generateQuiz:(...args:Parameters<typeof generateQuiz> extends [string,...infer Rest]?Rest:never)=>ReturnType<typeof generateQuiz>;
};
const realProvider:WorkerProvider={solve:(...args)=>solve(OPENAI_API_KEY.value(),...args),generateQuiz:(...args)=>generateQuiz(OPENAI_API_KEY.value(),...args)};
// Dependency injection is only available to server code/tests, never a callable input.
export async function handleRequest(event:{params:{uid:string;requestId:string}},provider:WorkerProvider=realProvider){
  const {uid,requestId}=event.params;const ref=db.doc(`users/${uid}/requests/${requestId}`);const period=dayPeriod();const usage=db.doc(`users/${uid}/usage/${period.id}`);const metrics=db.doc(`metrics/${period.id}`);let cacheKey='';let reserved=false;let dispatched=false;
  try{
    const claimed=await db.runTransaction(async tx=>{const snap=await tx.get(ref);if(snap.data()?.status!=='pending')return false;tx.update(ref,{status:'processing',phase:'preparing',updatedAt:Date.now()});return true;});if(!claimed)return;
    const request=(await ref.get()).data()!;await active(uid);
    let history:unknown[]=[];if(request.kind==='quiz'){const recent=await db.collection(`users/${uid}/questions`).where('subject','==',request.subject).orderBy('createdAt','desc').limit(10).get();history=recent.docs.map(d=>({text:d.data().text,concepts:d.data().solution?.concepts??[]}));if(!history.length)throw new HttpsError('failed-precondition','Hãy hỏi vài câu trong môn này trước khi luyện tập.');}
    cacheKey=fingerprint({uid,kind:request.kind,text:request.text??null,image:request.imageDigest??null,subject:request.subjectHint??request.subject??null,parent:request.parent??null,mode:request.mode??null,level:request.profile.educationLevel,style:request.profile.explanationStyle,model:request.model,prompt:request.promptVersion,schema:request.schemaVersion,history});
    const cacheRef=db.doc(`users/${uid}/cache/${cacheKey}`);
    const cached=await db.runTransaction(async tx=>{
      const [a,p,u,c]=await Promise.all([tx.get(db.doc(`accounts/${uid}`)),tx.get(db.doc('settings/quota')),tx.get(usage),tx.get(cacheRef)]);
      if(a.data()?.status!=='active')throw new HttpsError('permission-denied','Tài khoản đã bị khóa.');
      if(request.kind==='answer'&&c.exists&&c.data()!.expiresAt>Date.now())return c.data()!.solution;
      const limit=a.data()?.dailyLimit??p.data()?.dailyLimit??20;
      if(!canReserve(u.data()?.used??0,u.data()?.reserved??0,limit))throw new HttpsError('resource-exhausted','Bạn đã dùng hết lượt hỏi hôm nay.');
      tx.set(usage,{used:u.data()?.used??0,reserved:(u.data()?.reserved??0)+1,resetAt:period.resetAt},{merge:true});tx.update(ref,{period:period.id,quotaReserved:true,cacheKey,policyLimit:limit});return null;
    });
    if(cached){await finalize(uid,requestId,request,cached,null,cacheKey,true,period.id);return;}
    reserved=true;
    let image:Awaited<ReturnType<typeof inspectImage>>|undefined;
    if(request.imagePath){image=await inspectImage(uid,request.imagePath,requestId);if(image.digest!==request.imageDigest||image.generation!==request.imageGeneration)throw new HttpsError('invalid-argument','Ảnh đã thay đổi. Hãy gửi yêu cầu mới.');}
    await db.runTransaction(async tx=>{const a=await tx.get(db.doc(`accounts/${uid}`));if(a.data()?.status!=='active')throw new HttpsError('permission-denied','Tài khoản đã bị khóa.');tx.update(ref,{phase:'dispatched',dispatchedAt:Date.now()});tx.set(metrics,{providerCalls:inc(1)},{merge:true});});dispatched=true;
    if(request.kind==='quiz'){
      const result=await provider.generateQuiz(request.model,history,request.subject);
      await db.runTransaction(async tx=>{const state=await tx.get(ref);if(['succeeded','failed'].includes(state.data()?.status))return;tx.create(db.doc(`quizKeys/${requestId}`),{uid,questions:result.quiz.questions});tx.create(db.doc(`users/${uid}/quizAttempts/${requestId}`),{subject:request.subject,questions:result.quiz.questions.map((q,index)=>({index,prompt:q.prompt,options:q.options})),answers:{},correct:0,answered:0,createdAt:Date.now()});settle(tx,ref,usage,metrics,result.usage);tx.update(ref,{status:'succeeded',phase:'complete',resultId:requestId,updatedAt:Date.now()});});
    }else{
      const result=await provider.solve(request.model,request.profile,request.text,image,request.parent,request.mode);
      await finalize(uid,requestId,request,result.solution,result.usage,cacheKey,false,period.id);
    }
  }catch(e){
    await db.runTransaction(async tx=>{const s=await tx.get(ref);if(['succeeded','failed'].includes(s.data()?.status))return;tx.update(ref,{status:'failed',phase:dispatched?'outcome_unknown':'complete',error:errorMessage(e),providerErrorCode:dispatched?providerCode(e):null,usageUnknown:dispatched,updatedAt:Date.now()});if(reserved)tx.set(usage,{reserved:inc(-1)},{merge:true});tx.set(metrics,{errors:inc(1),unknownUsage:inc(dispatched?1:0)},{merge:true});});
    // Never log provider exception objects: they can include private input.
  }
}
export const processRequest=onDocumentCreated({document:'users/{uid}/requests/{requestId}',secrets:[OPENAI_API_KEY],timeoutSeconds:120,retry:false},event=>handleRequest(event));
function settle(tx:FirebaseFirestore.Transaction,ref:FirebaseFirestore.DocumentReference,usage:FirebaseFirestore.DocumentReference,metrics:FirebaseFirestore.DocumentReference,actual:{inputTokens:number;outputTokens:number}|null){
  tx.set(usage,{reserved:inc(-1),used:inc(1),inputTokens:inc(actual?.inputTokens??0),outputTokens:inc(actual?.outputTokens??0),unknownUsage:inc(actual?0:1)},{merge:true});
  tx.set(metrics,{inputTokens:inc(actual?.inputTokens??0),outputTokens:inc(actual?.outputTokens??0),unknownUsage:inc(actual?0:1)},{merge:true});tx.set(ref,{usage:actual,quotaReserved:false},{merge:true});
}
async function finalize(uid:string,id:string,request:FirebaseFirestore.DocumentData,solution:unknown,actual:{inputTokens:number;outputTokens:number}|null,key:string,hit:boolean,period:string){
  const ref=db.doc(`users/${uid}/requests/${id}`),question=db.doc(`users/${uid}/questions/${id}`),unique=db.doc(`users/${uid}/fingerprints/${key}`),summary=db.doc(`users/${uid}/progress/summary`);
  await db.runTransaction(async tx=>{const [state,known]=await Promise.all([tx.get(ref),tx.get(unique)]);if(['succeeded','failed'].includes(state.data()?.status))return;const s=solution as Record<string,unknown>;
    tx.create(question,{text:request.text,imagePath:request.imagePath,subject:s.subject,solution,bookmarked:false,createdAt:Date.now(),requestId:id});
    tx.update(ref,{status:'succeeded',phase:'complete',resultId:id,cacheHit:hit,updatedAt:Date.now()});
    tx.set(summary,{totalQuestions:inc(1),distinctQuestions:inc(known.exists?0:1),[`subject_${s.subject}`]:inc(1)},{merge:true});if(!known.exists)tx.create(unique,{createdAt:Date.now()});
    if(hit)tx.set(db.doc(`metrics/${period}`),{cacheHits:inc(1)},{merge:true});else {settle(tx,ref,db.doc(`users/${uid}/usage/${period}`),db.doc(`metrics/${period}`),actual);tx.set(db.doc(`users/${uid}/cache/${key}`),{solution,expiresAt:Date.now()+30*86400_000});}
  });
}
export const getQuota=onCall(options,async r=>{const uid=uidOf(r);const [a,p,u]=await Promise.all([active(uid),db.doc('settings/quota').get(),db.doc(`users/${uid}/usage/${dayPeriod().id}`).get()]);const limit=a.data()?.dailyLimit??p.data()?.dailyLimit??20;return {limit,used:u.data()?.used??0,reserved:u.data()?.reserved??0,remaining:Math.max(0,limit-(u.data()?.used??0)-(u.data()?.reserved??0)),resetAt:dayPeriod().resetAt,timezone:'Asia/Bangkok'};});
export const setBookmark=onCall(options,async r=>{const uid=uidOf(r);await active(uid);const v=parse(z.object({questionId:idSchema,value:z.boolean()}).strict(),r.data);const ref=db.doc(`users/${uid}/questions/${v.questionId}`);if(!(await ref.get()).exists)throw new HttpsError('not-found','Không tìm thấy câu hỏi.');await ref.update({bookmarked:v.value});return {ok:true};});
export const submitQuizAnswer=onCall(options,async r=>{
  const uid=uidOf(r);await active(uid);const v=parse(z.object({attemptId:idSchema,index:z.number().int().min(0).max(4),choice:z.number().int().min(0).max(5)}).strict(),r.data);
  return db.runTransaction(async tx=>{const ref=db.doc(`users/${uid}/quizAttempts/${v.attemptId}`);const [a,k]=await Promise.all([tx.get(ref),tx.get(db.doc(`quizKeys/${v.attemptId}`))]);if(!a.exists||k.data()?.uid!==uid)throw new HttpsError('not-found','Không tìm thấy bài luyện tập.');const item=k.data()!.questions[v.index];if(!item||v.choice>=item.options.length)throw new HttpsError('invalid-argument','Lựa chọn không hợp lệ.');const old=a.data()!.answers[String(v.index)];if(old){if(old.choice!==v.choice)throw new HttpsError('already-exists','Câu này đã được trả lời.');return old;}
    const result={choice:v.choice,correct:v.choice===item.correctIndex,correctIndex:item.correctIndex,explanation:item.explanation};
    const answered=Number(a.data()!.answered??0)+1,correct=Number(a.data()!.correct??0)+(result.correct?1:0);
    const completed=answered===a.data()!.questions.length;
    tx.update(ref,{[`answers.${v.index}`]:result,answered,correct,...(completed?{completed:true,completedAt:Date.now(),score:correct/answered*10}:{})});
    tx.set(db.doc(`users/${uid}/progress/summary`),{answered:inc(1),correct:inc(result.correct?1:0)},{merge:true});return result;});
});
export const getLearningDashboard=onCall(options,async r=>{
  const uid=uidOf(r);await active(uid);
  const questions=db.collection(`users/${uid}/questions`),quizzes=db.collection(`users/${uid}/quizAttempts`);
  const [q,all,finished,unique,summary,bySubject]=await Promise.all([
    questions.count().get(),
    quizzes.aggregate({count:AggregateField.count(),answered:AggregateField.sum('answered'),correct:AggregateField.sum('correct')}).get(),
    quizzes.where('completed','==',true).aggregate({count:AggregateField.count(),averageScore:AggregateField.average('score')}).get(),
    db.collection(`users/${uid}/fingerprints`).count().get(),db.doc(`users/${uid}/progress/summary`).get(),
    Promise.all(subjects.map(async subject=>({subject,count:(await questions.where('subject','==',subject).count().get()).data().count}))),
  ]);
  const totals=all.data(),completed=finished.data();
  return {totalQuestions:q.data().count,quizCount:totals.count,completedQuizCount:completed.count,
    averageScore:completed.averageScore??null,answered:totals.answered,correct:totals.correct,
    accuracy:accuracy(totals.correct,totals.answered),reviewSeconds:summary.data()?.reviewSeconds??0,
    subjects:bySubject.filter(s=>s.count>0).sort((a,b)=>b.count-a.count||a.subject.localeCompare(b.subject)),
    ...learningRewards(unique.data().count,totals.correct,completed.count),updatedAt:Date.now()};
});
// Explicit user recovery after the function's maximum runtime; never redispatch AI.
export const recoverRequest=onCall(options,async r=>{
  const uid=uidOf(r);await active(uid);const id=parse(idSchema,r.data.requestId);
  return db.runTransaction(async tx=>{const ref=db.doc(`users/${uid}/requests/${id}`);const snap=await tx.get(ref);const s=snap.data();
    if(!s) return {status:'not-found'};
    if(['succeeded','failed'].includes(s.status))return {status:s.status};
    if(Date.now()-Number(s.updatedAt??s.createdAt)<10*60_000)return {status:s.status};
    if(s.quotaReserved&&s.period)tx.set(db.doc(`users/${uid}/usage/${s.period}`),{reserved:inc(-1)},{merge:true});
    tx.update(ref,{status:'failed',quotaReserved:false,phase:'recovered',usageUnknown:s.phase==='dispatched',error:'Yêu cầu bị gián đoạn quá lâu. Lượt giữ chỗ đã được hoàn; không tự gọi lại AI.',updatedAt:Date.now()});
    return {status:'failed'};
  });
});
export const recordActivity=onCall(options,async r=>{const uid=uidOf(r);await active(uid);await db.runTransaction(async tx=>{const ref=db.doc(`accounts/${uid}`),a=await tx.get(ref);const now=Date.now();if(now-(a.data()?.lastActiveAt??0)<15*60_000)return;tx.update(ref,{lastActiveAt:now});tx.update(db.doc(`userDirectory/${uid}`),{lastActiveAt:now});});return {ok:true};});
export const recordReview=onCall(options,async r=>{const uid=uidOf(r);await active(uid);const v=parse(z.object({sessionId:idSchema,questionId:idSchema,sequence:z.number().int().positive()}).strict(),r.data);return db.runTransaction(async tx=>{const ref=db.doc(`users/${uid}/reviewSessions/${v.sessionId}`);const [old,q]=await Promise.all([tx.get(ref),tx.get(db.doc(`users/${uid}/questions/${v.questionId}`))]);if(!q.exists)throw new HttpsError('not-found','Không tìm thấy câu hỏi.');const now=Date.now();if((old.data()?.sequence??0)>=v.sequence)return {ok:true};const seconds=old.exists?Math.max(0,Math.min(15,Math.floor((now-old.data()!.at)/1000))):0;tx.set(ref,{sequence:v.sequence,at:now,questionId:v.questionId});tx.set(db.doc(`users/${uid}/progress/summary`),{reviewSeconds:inc(seconds)},{merge:true});return {ok:true};});});
export const markRead=onCall(options,async r=>{const uid=uidOf(r);await active(uid);const id=parse(idSchema,r.data.notificationId);const ref=db.doc(`users/${uid}/inbox/${id}`);await db.runTransaction(async tx=>{const s=await tx.get(ref);if(!s.exists)throw new HttpsError('not-found','Thông báo không tồn tại.');if(!s.data()?.readAt)tx.update(ref,{readAt:Date.now()});});return {ok:true};});
export const registerDevice=onCall(options,async r=>{const uid=uidOf(r);await active(uid);const v=parse(z.object({deviceId:z.string().min(1).max(200),token:z.string().min(1).max(4000),studyReminders:z.boolean()}).strict(),r.data);await db.doc(`users/${uid}/devices/${fingerprint(v.deviceId)}`).set({...v,updatedAt:Date.now()});return {ok:true};});
export const unregisterDevice=onCall(options,async r=>{const uid=uidOf(r);const deviceId=parse(z.string().min(1).max(200),r.data.deviceId);await db.doc(`users/${uid}/devices/${fingerprint(deviceId)}`).delete();return {ok:true};});

export const adminUsers=onCall(options,async r=>{
  await admin(r);const v=parse(z.object({search:z.string().max(100).default(''),field:z.enum(['nameKey','emailKey']).default('nameKey'),status:z.enum(['all','active','blocked']).default('all'),inactiveDays:z.number().int().min(0).max(3650).default(0),neverActive:z.boolean().default(false),cursor:z.object({value:z.union([z.string(),z.number()]),id:z.string()}).nullable().default(null)}).strict(),r.data);
  let query:FirebaseFirestore.Query=db.collection('userDirectory');if(v.status!=='all')query=query.where('status','==',v.status);
  const search=fold(v.search);if(search&&(v.inactiveDays||v.neverActive))throw new HttpsError('invalid-argument','Tìm tiền tố và lọc không hoạt động dùng riêng ở phiên bản này.');
  const order=search?v.field:v.inactiveDays||v.neverActive?'lastActiveAt':'createdAt';
  if(search)query=query.where(v.field,'>=',search).where(v.field,'<=',search+'\uf8ff');
  if(v.neverActive)query=query.where('lastActiveAt','==',null);else if(v.inactiveDays)query=query.where('lastActiveAt','>',0).where('lastActiveAt','<',Date.now()-v.inactiveDays*86400_000);
  query=query.orderBy(order).orderBy('__name__');if(v.cursor)query=query.startAfter(v.cursor.value,v.cursor.id);const docs=(await query.limit(21).get()).docs;const page=docs.slice(0,20);const last=page.at(-1);return {users:page.map(d=>({id:d.id,...d.data()})),nextCursor:docs.length>20&&last?{value:last.data()[order],id:last.id}:null};
});
export const adminChangeAccount=onCall(options,async r=>{
  const actor=await admin(r);const v=parse(z.object({operationId:idSchema,targetUid:z.string().min(1).max(128),expectedVersion:z.number().int().positive(),status:z.enum(['active','blocked']).optional(),dailyLimit:z.number().int().min(0).max(1000).nullable().optional(),reason:z.string().trim().min(5).max(500)}).strict().refine(v=>v.status!==undefined||v.dailyLimit!==undefined),r.data);
    await db.runTransaction(async tx=>{const ref=db.doc(`accounts/${v.targetUid}`),audit=db.doc(`adminAudit/${v.operationId}`);const [a,log]=await Promise.all([tx.get(ref),tx.get(audit)]);const payloadHash=fingerprint({actor,...v});if(log.exists){if(log.data()?.payloadHash!==payloadHash)throw new HttpsError('already-exists','Mã thao tác đã được dùng cho thay đổi khác.');return;}if(!a.exists)throw new HttpsError('not-found','Không tìm thấy tài khoản.');if(a.data()?.version!==v.expectedVersion)throw new HttpsError('aborted','Dữ liệu đã thay đổi. Hãy tải lại.');const before={status:a.data()?.status,dailyLimit:a.data()?.dailyLimit??null};const after={status:v.status??before.status,dailyLimit:v.dailyLimit===undefined?before.dailyLimit:v.dailyLimit};tx.update(ref,{...after,version:inc(1)});tx.update(db.doc(`userDirectory/${v.targetUid}`),after);tx.create(audit,{actor,target:v.targetUid,action:'account.update',before,after,reason:v.reason,payloadHash,createdAt:Date.now()});});
  if(v.status)try{await getAuth().updateUser(v.targetUid,{disabled:v.status==='blocked'});if(v.status==='blocked')await getAuth().revokeRefreshTokens(v.targetUid);}catch{await db.doc(`accounts/${v.targetUid}`).update({authSyncPending:true});}
  return {ok:true};
});
export const adminUserDetail=onCall(options,async r=>{await admin(r);const uid=parse(z.string().min(1).max(128),r.data.uid);const [a,d,u]=await Promise.all([db.doc(`accounts/${uid}`).get(),db.doc(`userDirectory/${uid}`).get(),db.doc(`users/${uid}/usage/${dayPeriod().id}`).get()]);if(!a.exists)throw new HttpsError('not-found','Không tìm thấy tài khoản.');return {id:uid,...d.data(),...a.data(),usage:u.data()??{used:0,reserved:0}};});
export const adminSetDefaultQuota=onCall(options,async r=>{const actor=await admin(r);const v=parse(z.object({operationId:idSchema,dailyLimit:z.number().int().min(0).max(1000),reason:z.string().trim().min(5).max(500)}).strict(),r.data);await db.runTransaction(async tx=>{const ref=db.doc('settings/quota'),log=db.doc(`adminAudit/${v.operationId}`);const [p,l]=await Promise.all([tx.get(ref),tx.get(log)]);if(l.exists)return;tx.set(ref,{dailyLimit:v.dailyLimit,timezone:'Asia/Bangkok',version:(p.data()?.version??0)+1});tx.create(log,{actor,action:'quota.default',target:'default',before:p.data()??{dailyLimit:20},after:{dailyLimit:v.dailyLimit},reason:v.reason,createdAt:Date.now()});});return {ok:true};});
export const adminDashboard=onCall(options,async r=>{await admin(r);const day=dayPeriod();const midnight=day.resetAt-86400_000;const [total,dau,wau,mau,metrics,policy]=await Promise.all([db.collection('accounts').count().get(),db.collection('userDirectory').where('lastActiveAt','>=',midnight).count().get(),db.collection('userDirectory').where('lastActiveAt','>=',midnight-6*86400_000).count().get(),db.collection('userDirectory').where('lastActiveAt','>=',midnight-29*86400_000).count().get(),db.doc(`metrics/${day.id}`).get(),db.doc('settings/quota').get()]);return {accounts:total.data().count,dau:dau.data().count,wau:wau.data().count,mau:mau.data().count,day:day.id,metrics:metrics.data()??{},dailyLimit:policy.data()?.dailyLimit??20};});
export const adminAudit=onCall(options,async r=>{await admin(r);let q=db.collection('adminAudit').orderBy('createdAt','desc').orderBy('__name__','desc').limit(20);if(r.data?.cursor){const c=parse(z.object({at:z.number(),id:z.string()}),r.data.cursor);q=q.startAfter(c.at,c.id);}const s=await q.get();return {items:s.docs.map(d=>({id:d.id,...d.data()})),nextCursor:s.size===20?{at:s.docs.at(-1)!.data().createdAt,id:s.docs.at(-1)!.id}:null};});

const audienceSchema=z.object({type:z.enum(['one','all','inactive']),uid:z.string().max(128).default(''),days:z.number().int().min(1).max(3650).default(30)}).strict();
// G2 bounded cohort: a single server query snapshot, capped at 200 recipients.
async function recipients(a:z.infer<typeof audienceSchema>){let q:FirebaseFirestore.Query=db.collection('userDirectory').where('status','==','active');if(a.type==='one')q=q.where('__name__','==',a.uid);if(a.type==='inactive')q=q.where('lastActiveAt','>',0).where('lastActiveAt','<',Date.now()-a.days*86400_000);const s=await q.limit(201).get();if(s.size>200)throw new HttpsError('resource-exhausted','Nhóm quá 200 người. Hãy chọn nhóm nhỏ hơn.');return s.docs.map(d=>d.id);}
export const adminPreviewNotification=onCall(options,async r=>{await admin(r);return {count:(await recipients(parse(audienceSchema,r.data))).length};});
export const adminSendNotification=onCall(options,async r=>{const actor=await admin(r);const v=parse(z.object({operationId:idSchema,audience:audienceSchema,title:z.string().trim().min(1).max(100),body:z.string().trim().min(1).max(1000),type:z.enum(['system','study'])}).strict(),r.data);const job=db.doc(`notificationJobs/${v.operationId}`);if((await job.get()).exists)return {jobId:v.operationId};const ids=await recipients(v.audience);await db.runTransaction(async tx=>{const old=await tx.get(job);if(old.exists)return;tx.create(job,{actor,title:v.title,body:v.body,type:v.type,recipients:ids,audience:v.audience,snapshotAt:Date.now(),status:'queued',inboxCreated:0,pushAccepted:0,pushFailed:0,createdAt:Date.now()});tx.create(db.doc(`adminAudit/${v.operationId}`),{actor,action:'notification.send',target:v.operationId,before:null,after:{title:v.title,recipients:ids.length},reason:'Gửi thông báo đã xác nhận',createdAt:Date.now()});});return {jobId:v.operationId,count:ids.length};});
export const processNotification=onDocumentCreated({document:'notificationJobs/{jobId}',timeoutSeconds:120,retry:false},async event=>{const job=event.data?.data();if(!job)return;const claimed=await db.runTransaction(async tx=>{const snap=await tx.get(event.data!.ref);if(snap.data()?.status!=='queued')return false;tx.update(event.data!.ref,{status:'processing'});return true;});if(!claimed)return;const jobId=event.params.jobId;let inboxCreated=0,pushAccepted=0,pushFailed=0;for(const uid of job.recipients as string[]){const inbox=db.doc(`users/${uid}/inbox/${jobId}`);try{await inbox.create({title:job.title,body:job.body,type:job.type,createdAt:Date.now(),readAt:null});inboxCreated++;}catch(e){if((e as {code?:number}).code!==6){pushFailed++;continue;}}
    const marker=db.doc(`notificationJobs/${jobId}/deliveries/${uid}`);const claimed=await db.runTransaction(async tx=>{const old=await tx.get(marker);if(old.exists)return false;tx.create(marker,{push:'dispatching',at:Date.now()});return true;});if(!claimed)continue;
    const devices=await db.collection(`users/${uid}/devices`).get();for(const d of devices.docs){if(job.type==='study'&&!d.data().studyReminders)continue;try{await getMessaging().send({token:d.data().token,notification:{title:'AI Study Mentor',body:'Bạn có thông báo mới. Mở ứng dụng để xem.'},data:{jobId},android:{collapseKey:jobId}});pushAccepted++;}catch{pushFailed++;}}
    await marker.update({push:'attempted'});
  }await event.data!.ref.update({status:pushFailed?'partial':'completed',inboxCreated,pushAccepted,pushFailed,finishedAt:Date.now()});});
export const adminNotificationJobs=onCall(options,async r=>{await admin(r);const s=await db.collection('notificationJobs').orderBy('createdAt','desc').limit(20).get();return {items:s.docs.map(d=>{const {recipients,...safe}=d.data();return {id:d.id,...safe,recipientCount:recipients.length};})};});
