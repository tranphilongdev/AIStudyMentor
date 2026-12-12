// Integration against the running local emulator. AI tests are opt-in and make real billable requests.
import test from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {initializeApp as adminApp} from 'firebase-admin/app';
import {getAuth as adminAuth} from 'firebase-admin/auth';
import {getFirestore as adminDb} from 'firebase-admin/firestore';
import {initializeApp,deleteApp} from 'firebase/app';
import {getAuth,connectAuthEmulator,createUserWithEmailAndPassword,signInWithEmailAndPassword} from 'firebase/auth';
import {getFunctions,connectFunctionsEmulator,httpsCallable} from 'firebase/functions';
import {getStorage,connectStorageEmulator,ref,uploadBytes} from 'firebase/storage';
process.env.FIREBASE_AUTH_EMULATOR_HOST='127.0.0.1:9099';process.env.FIRESTORE_EMULATOR_HOST='127.0.0.1:8080';
const projectId='demo-ai-study-mentor';adminApp({projectId});const db=adminDb();const apps=[];
function client(name){const app=initializeApp({apiKey:'demo-emulator-key',projectId,storageBucket:`${projectId}.appspot.com`},name);apps.push(app);const auth=getAuth(app),functions=getFunctions(app);connectAuthEmulator(auth,'http://127.0.0.1:9099',{disableWarnings:true});connectFunctionsEmulator(functions,'127.0.0.1',5001);const storage=getStorage(app);connectStorageEmulator(storage,'127.0.0.1',9199);return {auth,storage,call:async(name,data={})=>(await httpsCallable(functions,name)(data)).data};}
const run=Date.now(),a=client(`test-a-${run}`),b=client(`test-b-${run}`),admin=client(`test-admin-${run}`);
await signInWithEmailAndPassword(admin.auth,'admin@mentor.test','MentorDev!2026');
for(const [label,c] of [['a',a],['b',b]]){await createUserWithEmailAndPassword(c.auth,`fixture-${label}-${run}@mentor.test`,'MentorDev!2026');await c.call('ensureProfile');await c.call('updateProfile',{displayName:`Kiểm thử ${label.toUpperCase()}`,educationLevel:'HIGH_SCHOOL',explanationStyle:'CONCISE',subjects:['MATHEMATICS'],onboardingCompleted:true});}
test.after(async()=>{await Promise.all(apps.map(deleteApp));});
const aUid=a.auth.currentUser.uid,bUid=b.auth.currentUser.uid;
test('student cannot call admin or inject privileged profile fields',async()=>{await assert.rejects(a.call('adminDashboard'),e=>e.code==='functions/permission-denied');await assert.rejects(a.call('updateProfile',{displayName:'A',educationLevel:'HIGH_SCHOOL',subjects:['MATHEMATICS'],explanationStyle:'CONCISE',onboardingCompleted:true,admin:true}));});
test('admin status change blocks a still-authenticated student and creates audit',async()=>{const detail=await admin.call('adminUserDetail',{uid:bUid});const operationId=randomUUID();await admin.call('adminChangeAccount',{operationId,targetUid:bUid,expectedVersion:detail.version,status:'blocked',reason:'Kiểm thử token đang còn hiệu lực'});await assert.rejects(b.call('getQuota'),e=>e.code==='functions/permission-denied');assert.equal((await db.doc(`adminAudit/${operationId}`).get()).data().after.status,'blocked');const next=await admin.call('adminUserDetail',{uid:bUid});await admin.call('adminChangeAccount',{operationId:randomUUID(),targetUid:bUid,expectedVersion:next.version,status:'active',reason:'Khôi phục tài khoản kiểm thử'});});
test('quiz grading is server-owned and replay-safe without exposing the key',async()=>{const id=randomUUID();await db.doc(`quizKeys/${id}`).set({uid:aUid,questions:[{options:['1','2'],correctIndex:1,explanation:'1+1=2'}]});await db.doc(`users/${aUid}/quizAttempts/${id}`).set({questions:[{index:0,prompt:'1+1?',options:['1','2']}],answers:{},correct:0,answered:0});const v={attemptId:id,index:0,choice:1};assert.equal((await a.call('submitQuizAnswer',v)).correct,true);await a.call('submitQuizAnswer',v);const saved=(await db.doc(`users/${aUid}/quizAttempts/${id}`).get()).data();assert.equal(saved.answered,1);assert.equal(saved.correct,1);assert.equal(saved.questions[0].correctIndex,undefined);await assert.rejects(a.call('submitQuizAnswer',{...v,choice:0}));await assert.rejects(b.call('submitQuizAnswer',v));});
test('notification recipient snapshot and inbox are idempotent',async()=>{const operationId=randomUUID();const v={operationId,audience:{type:'one',uid:aUid,days:30},title:'Kiểm thử hộp thư',body:'Dữ liệu kiểm thử trên emulator, không phải thông báo thật.',type:'system'};const preview=await admin.call('adminPreviewNotification',v.audience);assert.equal(preview.count,1);await admin.call('adminSendNotification',v);await admin.call('adminSendNotification',v);for(let i=0;i<30;i++){if((await db.doc(`users/${aUid}/inbox/${operationId}`).get()).exists)break;await new Promise(r=>setTimeout(r,500));}const inbox=db.doc(`users/${aUid}/inbox/${operationId}`);assert.equal((await inbox.get()).exists,true);assert.equal((await db.doc(`users/${bUid}/inbox/${operationId}`).get()).exists,false);await a.call('markRead',{notificationId:operationId});const at=(await inbox.get()).data().readAt;await a.call('markRead',{notificationId:operationId});assert.equal((await inbox.get()).data().readAt,at);});

async function waitRequest(uid,id){for(let i=0;i<120;i++){const snap=await db.doc(`users/${uid}/requests/${id}`).get();if(['succeeded','failed'].includes(snap.data()?.status))return snap.data();await new Promise(r=>setTimeout(r,1000));}throw new Error('Request did not finish within 120 seconds');}
test('dashboard uses all owner history, completed quiz scores and replay-safe XP',async()=>{
 const c=client(`learning-${run}`);await createUserWithEmailAndPassword(c.auth,`learning-${run}@mentor.test`,'MentorDev!2026');await c.call('ensureProfile');const uid=c.auth.currentUser.uid;
 const empty=await c.call('getLearningDashboard');assert.equal(empty.averageScore,null);assert.equal(empty.xp,0);
 const batch=db.batch();for(let i=0;i<25;i++){const id=randomUUID();batch.set(db.doc(`users/${uid}/questions/${id}`),{text:`MÔ PHỎNG KIỂM THỬ ${i}`,subject:i<20?'MATHEMATICS':'PHYSICS',createdAt:Date.now()-i,bookmarked:false,solution:{answer:'fixture'}});batch.set(db.doc(`users/${uid}/fingerprints/${id}`),{createdAt:Date.now()});}await batch.commit();
 const id=randomUUID();const questions=Array.from({length:5},(_,index)=>({index,prompt:'FIXTURE: 1+1?',options:['1','2']}));await db.doc(`quizKeys/${id}`).set({uid,questions:questions.map(q=>({...q,correctIndex:1,explanation:'FIXTURE: 1+1=2'}))});await db.doc(`users/${uid}/quizAttempts/${id}`).set({questions,answers:{},correct:0,answered:0});
 for(let index=0;index<5;index++){const payload={attemptId:id,index,choice:index===0?0:1};await Promise.all([c.call('submitQuizAnswer',payload),c.call('submitQuizAnswer',payload)]);}
 const stats=await c.call('getLearningDashboard');assert.equal(stats.totalQuestions,25);assert.equal(stats.quizCount,1);assert.equal(stats.completedQuizCount,1);assert.equal(stats.averageScore,8);assert.equal(stats.accuracy,80);assert.equal(stats.xp,278);assert.equal(stats.subjects[0].subject,'MATHEMATICS');assert.equal(stats.subjects[0].count,20);assert.ok(stats.badges.find(b=>b.id==='first-quiz').earned);
 assert.equal((await b.call('getLearningDashboard')).totalQuestions,0);
 await assert.rejects(c.call('updateProfile',{displayName:'XP attack',educationLevel:'HIGH_SCHOOL',subjects:['MATHEMATICS'],explanationStyle:'CONCISE',onboardingCompleted:true,xp:9999}));
});
test('stale request recovery refunds once and never redispatches provider',async()=>{
 const id=randomUUID(),fresh=randomUUID(),period='2099-01-01';await db.doc(`users/${aUid}/usage/${period}`).set({reserved:1,used:0});
 await db.doc(`users/${aUid}/requests/${id}`).set({status:'processing',phase:'dispatched',period,quotaReserved:true,updatedAt:Date.now()-11*60_000});
 await db.doc(`users/${aUid}/requests/${fresh}`).set({status:'processing',updatedAt:Date.now()});
 assert.equal((await a.call('recoverRequest',{requestId:fresh})).status,'processing');
 await Promise.all([a.call('recoverRequest',{requestId:id}),a.call('recoverRequest',{requestId:id})]);assert.equal((await db.doc(`users/${aUid}/usage/${period}`).get()).data().reserved,0);assert.equal((await db.doc(`users/${aUid}/requests/${id}`).get()).data().usageUnknown,true);
 assert.equal((await b.call('recoverRequest',{requestId:id})).status,'not-found');
});
let liveAvailable=false;
test('LIVE AI text request persists after disconnect; retries and exact cache avoid duplicate usage',{skip:process.env.MENTOR_LIVE_AI!=='1',timeout:180000},async()=>{
 const id=randomUUID(),payload={requestId:id,text:'Tính 2 + 2. Giải thích trong một câu ngắn.',imagePath:null,subjectHint:'MATHEMATICS'};
 await Promise.all(Array.from({length:5},()=>a.call('submitQuestion',payload)));
 const result=await waitRequest(aUid,id);assert.equal(result.status,'succeeded',`Real provider unavailable: ${result.error}`);liveAvailable=true;
 const solution=(await db.doc(`users/${aUid}/questions/${id}`).get()).data().solution;assert.match(solution.answer,/4/);assert.ok(result.usage?.inputTokens>0);
 await assert.rejects(a.call('submitQuestion',{...payload,text:'Nội dung khác'}),e=>e.code==='functions/already-exists');
 const second=randomUUID();await a.call('submitQuestion',{...payload,requestId:second});const cached=await waitRequest(aUid,second);assert.equal(cached.status,'succeeded');assert.equal(cached.cacheHit,true);assert.equal((await a.call('getQuota')).used,1);
});
test('LIVE image-only request is analyzed by real AI',{skip:process.env.MENTOR_LIVE_AI!=='1',timeout:180000},async t=>{
 if(!liveAvailable){t.skip('Provider unavailable in preceding live test');return;}
 const id=randomUUID(),path=`private/${aUid}/questions/${id}/math.png`;await uploadBytes(ref(a.storage,path),readFileSync('.tooling/math-fixture.png'),{contentType:'image/png'});
 await a.call('submitQuestion',{requestId:id,text:'',imagePath:path,subjectHint:'MATHEMATICS'});const result=await waitRequest(aUid,id);assert.equal(result.status,'succeeded',result.error);const q=(await db.doc(`users/${aUid}/questions/${id}`).get()).data();assert.match(q.solution.answer,/8/);assert.ok(result.usage.inputTokens>0);
});
test('LIVE 20 simultaneous worker deliveries cannot exceed 3 reserved questions',{skip:process.env.MENTOR_LIVE_AI!=='1',timeout:180000},async t=>{
 if(!liveAvailable){t.skip('Provider unavailable');return;}
 const c=client(`quota-${run}`);await createUserWithEmailAndPassword(c.auth,`quota-${run}@mentor.test`,'MentorDev!2026');await c.call('ensureProfile');await c.call('updateProfile',{displayName:'Kiểm thử đồng thời',educationLevel:'HIGH_SCHOOL',explanationStyle:'CONCISE',subjects:['MATHEMATICS'],onboardingCompleted:true});const uid=c.auth.currentUser.uid;
 await db.doc(`accounts/${uid}`).update({dailyLimit:3});const profile=(await db.doc(`users/${uid}`).get()).data();const batch=db.batch();const ids=Array.from({length:20},()=>randomUUID());ids.forEach((id,i)=>batch.create(db.doc(`users/${uid}/requests/${id}`),{kind:'answer',text:`Tính ${i}+1. Trả lời một câu.`,imagePath:null,imageDigest:null,subjectHint:'MATHEMATICS',parent:null,mode:'answer',profile,model:'gpt-5.4-mini',promptVersion:'mentor-v1',schemaVersion:1,status:'pending',createdAt:Date.now(),updatedAt:Date.now()}));await batch.commit();const results=await Promise.all(ids.map(id=>waitRequest(uid,id)));assert.equal(results.filter(r=>r.status==='succeeded').length,3);const quota=await c.call('getQuota');assert.equal(quota.used,3);assert.equal(quota.reserved,0);assert.equal(quota.remaining,0);
});
test('LIVE quiz generation uses real AI and returns immediate server feedback',{skip:process.env.MENTOR_LIVE_AI!=='1',timeout:180000},async t=>{
 if(!liveAvailable){t.skip('Provider unavailable in preceding live test');return;}
 const id=randomUUID();await a.call('createQuiz',{requestId:id,subject:'MATHEMATICS'});
 const result=await waitRequest(aUid,id);assert.equal(result.status,'succeeded',result.error);assert.ok(result.usage.inputTokens>0);
 const attempt=(await db.doc(`users/${aUid}/quizAttempts/${id}`).get()).data();assert.equal(attempt.questions.length,5);assert.equal(attempt.questions[0].correctIndex,undefined);
 const feedback=await a.call('submitQuizAnswer',{attemptId:id,index:0,choice:0});assert.equal(typeof feedback.correct,'boolean');assert.ok(feedback.explanation.length>0);
});
