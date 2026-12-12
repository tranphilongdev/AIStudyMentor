import test from 'node:test';
import {readFileSync} from 'node:fs';
import {randomUUID} from 'node:crypto';
import {createRequire} from 'node:module';
const require=createRequire(import.meta.url);
const {initializeTestEnvironment,assertFails,assertSucceeds}=require('@firebase/rules-unit-testing');
const {doc,setDoc,getDoc,getDocs,collection,updateDoc,serverTimestamp}=require('firebase/firestore');

const env=await initializeTestEnvironment({projectId:'demo-ai-study-mentor',firestore:{host:'127.0.0.1',port:8080,rules:readFileSync('firestore.free.rules','utf8')}});
test.after(async()=>{await env.clearFirestore();await env.cleanup();});
const owner=env.authenticatedContext('library-owner').firestore();
const archive=()=>({text:'2 + 3?',answer:'5',subject:'MATHEMATICS',createdAt:serverTimestamp(),bookmarked:false,source:'chat_transcript',conversationId:randomUUID(),imageId:'',hasImage:false,answeredAt:Date.now()});
const path=()=>`users/library-owner/notes/${randomUUID()}`;

test('owner can archive a complete reply and query Library',async()=>{
 const ref=doc(owner,path());await assertSucceeds(setDoc(ref,archive()));
 await assertSucceeds(getDoc(ref));await assertSucceeds(getDocs(collection(owner,'users/library-owner/notes')));
 await assertSucceeds(updateDoc(ref,{bookmarked:true,subject:'PHYSICS'}));
});
test('another account and unauthenticated callers cannot read or write an archive',async()=>{
 const p=path();await setDoc(doc(owner,p),archive());
 for(const db of [env.authenticatedContext('other').firestore(),env.unauthenticatedContext().firestore()]){
  await assertFails(getDoc(doc(db,p)));await assertFails(setDoc(doc(db,path()),archive()));
  await assertFails(getDocs(collection(db,'users/library-owner/notes')));
 }
});
test('a saved reply cannot be rewritten or promoted into trusted fields',async()=>{
 const ref=doc(owner,path());await setDoc(ref,archive());
 for(const patch of [{answer:'forged'},{text:'changed'},{conversationId:randomUUID()},{createdAt:serverTimestamp()},{source:'user_note'},{score:100},{role:'admin'},{imageId:randomUUID()}])await assertFails(updateDoc(ref,patch));
 await assertFails(setDoc(doc(owner,path()),{...archive(),xp:999}));
});
test('empty or oversized answers, invalid subjects and IDs are rejected',async()=>{
 for(const patch of [{answer:''},{answer:'x'.repeat(16001)},{subject:'ADMIN'},{conversationId:'../other-user'},{answeredAt:-1},{bookmarked:'true'},{imageId:'https://external.test/image.png'}])await assertFails(setDoc(doc(owner,path()),{...archive(),...patch}));
 await assertFails(setDoc(doc(owner,'users/library-owner/notes/not-a-uuid'),archive()));
});
test('image-only questions work, but a textless imageless question does not',async()=>{
 await assertSucceeds(setDoc(doc(owner,path()),{...archive(),text:'',hasImage:true,imageId:randomUUID()}));
 await assertFails(setDoc(doc(owner,path()),{...archive(),text:''}));
 await assertFails(setDoc(doc(owner,path()),{...archive(),hasImage:false,imageId:randomUUID()}));
});
test('existing plain notes still work without pretending to contain an AI reply',async()=>{
 const ref=doc(owner,path());const note={text:'My own note',subject:'OTHER',createdAt:serverTimestamp(),bookmarked:false,source:'user_note'};
 await assertSucceeds(setDoc(ref,note));await assertSucceeds(updateDoc(ref,{bookmarked:true,subject:'HISTORY'}));
 await assertFails(setDoc(doc(owner,path()),{...note,answer:'Not a chat archive'}));
 await assertFails(setDoc(doc(owner,path()),{...note,bookmarked:true}));
});
