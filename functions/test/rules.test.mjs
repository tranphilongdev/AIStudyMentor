import test from 'node:test';
import {readFileSync} from 'node:fs';
import {initializeTestEnvironment,assertFails,assertSucceeds} from '@firebase/rules-unit-testing';
import {doc,setDoc,getDoc,updateDoc,collection,getDocs,deleteDoc} from 'firebase/firestore';
import {ref,uploadBytes,getBytes,deleteObject} from 'firebase/storage';
import {randomUUID} from 'node:crypto';
// Storage rules call firestore.get: use the same project ID as the running suite.
const env=await initializeTestEnvironment({projectId:'demo-ai-study-mentor',firestore:{host:'127.0.0.1',port:8080,rules:readFileSync('firestore.rules','utf8')},storage:{host:'127.0.0.1',port:9199,rules:readFileSync('storage.rules','utf8')}});
test.after(async()=>{await env.withSecurityRulesDisabled(async ctx=>{for(const uid of ['a','b','locked']){await deleteDoc(doc(ctx.firestore(),`users/${uid}/questions/q`));await deleteDoc(doc(ctx.firestore(),`users/${uid}`));await deleteDoc(doc(ctx.firestore(),`accounts/${uid}`));}await deleteDoc(doc(ctx.firestore(),'quizKeys/attempt'));});await env.cleanup();});
test('owner access, cross-account denial and server field protection',async()=>{
 await env.withSecurityRulesDisabled(async ctx=>{const db=ctx.firestore();for(const uid of ['a','b','locked']){await setDoc(doc(db,`accounts/${uid}`),{status:uid==='locked'?'blocked':'active'});await setDoc(doc(db,`users/${uid}`),{displayName:uid});await setDoc(doc(db,`users/${uid}/questions/q`),{text:'private'});}await setDoc(doc(db,'quizKeys/attempt'),{correctIndex:0});});
 const a=env.authenticatedContext('a').firestore(),b=env.authenticatedContext('b').firestore(),locked=env.authenticatedContext('locked').firestore(),admin=env.authenticatedContext('admin',{admin:true}).firestore();
 await assertSucceeds(getDoc(doc(a,'users/a/questions/q')));await assertSucceeds(getDocs(collection(a,'users/a/questions')));
 await assertFails(getDoc(doc(b,'users/a/questions/q')));await assertFails(getDocs(collection(b,'users/a/questions')));await assertFails(getDoc(doc(locked,'users/locked/questions/q')));
 await assertFails(getDoc(doc(admin,'users/a/questions/q')));await assertFails(getDoc(doc(a,'quizKeys/attempt')));
 for(const path of ['accounts/a','settings/quota','adminAudit/forged','adminGrants/a','users/a/progress/summary','users/a/quizAttempts/forged'])await assertFails(setDoc(doc(a,path),{admin:true,score:100,dailyLimit:999}));
 await assertFails(updateDoc(doc(a,'users/a'),{role:'admin'}));await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(),'users/a/questions/q')));
});
test('private images enforce ownership, MIME, size and immutable upload',{timeout:30000},async()=>{
 const a=env.authenticatedContext('a').storage(),b=env.authenticatedContext('b').storage();
 a.setMaxUploadRetryTime(1500);a.setMaxOperationRetryTime(1500);b.setMaxUploadRetryTime(1500);b.setMaxOperationRetryTime(1500);
 const path=`private/a/questions/${randomUUID()}/fixture.jpg`;
 const bytes=new Uint8Array([255,216,255,217]);
 await assertSucceeds(uploadBytes(ref(a,path),bytes,{contentType:'image/jpeg'}));
 await assertSucceeds(getBytes(ref(a,path)));await assertFails(getBytes(ref(b,path)));
 await assertFails(uploadBytes(ref(a,path),bytes,{contentType:'image/jpeg'}));
 await assertFails(uploadBytes(ref(b,path+'b'),bytes,{contentType:'image/jpeg'}));
 await assertFails(uploadBytes(ref(a,path+'wrong'),bytes,{contentType:'text/plain'}));
 await assertFails(uploadBytes(ref(a,path+'large'),new Uint8Array(4*1024*1024+1),{contentType:'image/jpeg'}));
 await assertFails(deleteObject(ref(a,path)));
 await env.withSecurityRulesDisabled(async ctx=>{await deleteObject(ref(ctx.storage(),path));});
});
