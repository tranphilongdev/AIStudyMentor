// Real Firestore transactions; provider fixture explicitly labelled. No API key or OpenAI request.
import test from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
process.env.GCLOUD_PROJECT='demo-mentor-worker-tests';
process.env.FIRESTORE_EMULATOR_HOST='127.0.0.1:8080';
process.env.FIREBASE_CONFIG=JSON.stringify({projectId:process.env.GCLOUD_PROJECT});
const {handleRequest}=await import('../lib/index.js');
const {getFirestore}=await import('firebase-admin/firestore');
const {dayPeriod}=await import('../lib/core.js');
const db=getFirestore();
const solution={subject:'MATHEMATICS',difficulty:'BASIC',needsClarification:false,clarification:'',answer:'MÔ PHỎNG KIỂM THỬ: 1+1=2',steps:['Fixture only'],formulas:[],concepts:[],keyPoints:[],commonMistakes:[],alternativeApproaches:[],followUpQuestions:[]};
test('20 concurrent worker deliveries reserve at most 3; replay and cache are free',{timeout:90000},async()=>{
 const uid=randomUUID();await db.doc(`accounts/${uid}`).set({status:'active',dailyLimit:3});
 let calls=0;const provider={solve:async()=>{calls++;await new Promise(r=>setTimeout(r,80));return {solution,usage:{inputTokens:10,outputTokens:20},providerId:'explicit-test-fixture'};},generateQuiz:async()=>{throw new Error('Not used')}};
 const profile={educationLevel:'HIGH_SCHOOL',explanationStyle:'CONCISE'};
 async function create(id,text){await db.doc(`users/${uid}/requests/${id}`).create({kind:'answer',status:'pending',text,imagePath:null,imageDigest:null,subjectHint:'MATHEMATICS',parent:null,mode:'answer',profile,model:'test-fixture',promptVersion:'v1',schemaVersion:1,createdAt:Date.now(),updatedAt:Date.now()});}
 const ids=Array.from({length:20},()=>randomUUID());await Promise.all(ids.map((id,i)=>create(id,`Question ${i}`)));
 await Promise.all(ids.map(requestId=>handleRequest({params:{uid,requestId}},provider)));
 const results=await Promise.all(ids.map(id=>db.doc(`users/${uid}/requests/${id}`).get()));
 const successes=results.filter(s=>s.data().status==='succeeded');assert.equal(successes.length,3);assert.equal(calls,3);
 const usage=()=>db.doc(`users/${uid}/usage/${dayPeriod().id}`).get();assert.equal((await usage()).data().used,3);assert.equal((await usage()).data().reserved,0);
 await Promise.all(ids.map(requestId=>handleRequest({params:{uid,requestId}},provider)));assert.equal(calls,3);
 const source=successes[0].data(),cachedId=randomUUID();await create(cachedId,source.text);await handleRequest({params:{uid,requestId:cachedId}},provider);assert.equal((await db.doc(`users/${uid}/requests/${cachedId}`).get()).data().cacheHit,true);assert.equal(calls,3);assert.equal((await usage()).data().used,3);
 await db.doc(`accounts/${uid}`).update({status:'blocked'});const denied=randomUUID();await create(denied,'blocked question');await handleRequest({params:{uid,requestId:denied}},provider);assert.equal(calls,3);assert.equal((await db.doc(`users/${uid}/requests/${denied}`).get()).data().status,'failed');
});

test('provider failure is visible, refunds reservation once and never silently retries',{timeout:30000},async()=>{
 const uid=randomUUID(),requestId=randomUUID();await db.doc(`accounts/${uid}`).set({status:'active',dailyLimit:3});
 await db.doc(`users/${uid}/requests/${requestId}`).set({kind:'answer',status:'pending',text:'EXPLICIT FAILURE FIXTURE',imagePath:null,profile:{educationLevel:'HIGH_SCHOOL',explanationStyle:'CONCISE'},model:'test-fixture',createdAt:Date.now(),updatedAt:Date.now()});
 let calls=0;const provider={solve:async()=>{calls++;throw Object.assign(new Error('Do not expose raw provider error'),{code:'credit_balance_exhausted',type:'insufficient_quota'})},generateQuiz:async()=>{throw new Error('Not used')}};
 await handleRequest({params:{uid,requestId}},provider);await handleRequest({params:{uid,requestId}},provider);
 const request=(await db.doc(`users/${uid}/requests/${requestId}`).get()).data(),usage=(await db.doc(`users/${uid}/usage/${dayPeriod().id}`).get()).data();
 assert.equal(calls,1);assert.equal(request.status,'failed');assert.match(request.error,/ngân sách API/);assert.equal(usage.used,0);assert.equal(usage.reserved,0);assert.equal(request.error.includes('raw provider'),false);
});
