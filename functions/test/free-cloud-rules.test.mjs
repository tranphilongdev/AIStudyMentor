import test from 'node:test';
import {readFileSync} from 'node:fs';
import {createRequire} from 'node:module';
const require=createRequire(import.meta.url);
const {initializeTestEnvironment,assertFails,assertSucceeds}=require('@firebase/rules-unit-testing');
const {doc,setDoc,getDoc,getDocs,collection,updateDoc,serverTimestamp,query,orderBy}=require('firebase/firestore');
import {randomUUID} from 'node:crypto';
const env=await initializeTestEnvironment({projectId:'demo-mentor-free',firestore:{host:'127.0.0.1',port:8080,rules:readFileSync('firestore.free.rules','utf8')}});
test.after(()=>env.cleanup());
const profile=()=>({displayName:'Rule test',educationLevel:'HIGH_SCHOOL',explanationStyle:'CONCISE',subjects:['MATHEMATICS'],onboardingCompleted:true,createdAt:serverTimestamp()});
test('free cloud profile validates owner fields, immutable creation time and denies privileged writes',async()=>{
 const a=env.authenticatedContext('owner').firestore(),b=env.authenticatedContext('other').firestore();
 await assertSucceeds(setDoc(doc(a,'users/owner'),profile()));
 await assertSucceeds(updateDoc(doc(a,'users/owner'),{displayName:'Updated name'}));
 await assertFails(getDoc(doc(b,'users/owner')));await assertFails(getDocs(collection(a,'users')));
 await assertFails(updateDoc(doc(a,'users/owner'),{admin:true}));await assertFails(updateDoc(doc(a,'users/owner'),{subjects:['FORGED']}));await assertFails(updateDoc(doc(a,'users/owner'),{createdAt:serverTimestamp()}));
 for(const path of ['accounts/owner','adminGrants/owner','users/owner/progress/summary','users/owner/questions/forged'])await assertFails(setDoc(doc(a,path),{score:999}));
});
test('chat transcripts stay private and ordered; no binary image, score or content overwrite',async()=>{
 const a=env.authenticatedContext('owner').firestore(),b=env.authenticatedContext('other').firestore();const cid=randomUUID(),base=`users/owner/chats/${cid}`;
 await assertSucceeds(setDoc(doc(a,base),{title:'Chat rule test',createdAt:serverTimestamp(),updatedAt:serverTimestamp()}));
 const message={role:'user',text:'Question',status:'complete',hasImage:false,source:'chat_transcript',createdAt:serverTimestamp(),error:'',sequence:0};
 const mid=randomUUID(),path=`${base}/messages/${mid}`;await assertSucceeds(setDoc(doc(a,path),message));
 await assertSucceeds(setDoc(doc(a,`${base}/messages/${randomUUID()}`),{...message,role:'assistant',text:'EXPLICIT TEST TRANSCRIPT',sequence:1}));
 await assertSucceeds(getDocs(query(collection(a,`${base}/messages`),orderBy('sequence','desc'))));
 await assertFails(getDoc(doc(b,base)));await assertFails(getDocs(collection(b,`${base}/messages`)));
 await assertFails(updateDoc(doc(a,path),{text:'rewrite'}));await assertFails(updateDoc(doc(a,path),{sequence:99}));
 await assertFails(setDoc(doc(a,`${base}/messages/${randomUUID()}`),{...message,role:'assistant',hasImage:true}));
 await assertFails(setDoc(doc(a,`${base}/messages/${randomUUID()}`),{...message,imageBase64:'forbidden',score:100}));
});
test('free cloud notes are private, labelled user content, immutable except bookmark',async()=>{
 const a=env.authenticatedContext('owner').firestore(),b=env.authenticatedContext('other').firestore();const path=`users/owner/notes/${randomUUID()}`;
 const note={text:'A private cloud note',subject:'MATHEMATICS',createdAt:serverTimestamp(),bookmarked:false,source:'user_note'};
 await assertSucceeds(setDoc(doc(a,path),note));await assertSucceeds(getDocs(collection(a,'users/owner/notes')));await assertSucceeds(updateDoc(doc(a,path),{bookmarked:true}));
 await assertFails(getDoc(doc(b,path)));await assertFails(updateDoc(doc(a,path),{text:'Overwrite'}));
 await assertFails(setDoc(doc(a,`users/owner/notes/${randomUUID()}`),{...note,source:'ai',solution:{answer:'forged'}}));
 await assertFails(setDoc(doc(env.unauthenticatedContext().firestore(),`users/owner/notes/${randomUUID()}`),note));
});
