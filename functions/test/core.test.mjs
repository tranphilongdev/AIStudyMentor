import test from 'node:test';
import assert from 'node:assert/strict';
import {dayPeriod,accuracy,inactiveAt,canReserve,fingerprint,fold,requestSchema,solutionSchema,quizSchema,learningRewards} from '../lib/core.js';
test('daily reset uses Bangkok midnight across UTC month boundary',()=>{
 assert.equal(dayPeriod(new Date('2026-11-30T16:59:59Z')).id,'2026-11-30');
 const p=dayPeriod(new Date('2026-11-30T17:00:00Z'));assert.equal(p.id,'2026-12-01');assert.equal(new Date(p.resetAt).toISOString(),'2026-12-01T17:00:00.000Z');
});
test('weighted accuracy and empty state',()=>{assert.equal(accuracy(1,10),10);assert.equal(accuracy(0,0),null);assert.throws(()=>accuracy(2,1));});
test('XP and badge thresholds use server totals and have honest empty state',()=>{
 const empty=learningRewards(0,0,0);assert.equal(empty.xp,0);assert.equal(empty.level,1);assert.ok(empty.badges.every(b=>!b.earned));
 const progress=learningRewards(10,20,5);assert.equal(progress.xp,240);assert.equal(progress.level,3);assert.equal(progress.nextLevelXp,300);assert.ok(progress.badges.every(b=>b.earned));
});
test('inactivity excludes never active and equality boundary',()=>{const now=Date.now(),cut=now-7*86400_000;assert.equal(inactiveAt(null,7,now),false);assert.equal(inactiveAt(cut,7,now),false);assert.equal(inactiveAt(cut-1,7,now),true);});
test('quota admission respects reservation and zero limit',()=>{assert.equal(canReserve(1,1,3),true);assert.equal(canReserve(1,2,3),false);assert.equal(canReserve(0,0,0),false);});
test('search folding preserves meaning in original cache input',()=>{assert.equal(fold('Đạo hàm'),'dao ham');assert.notEqual(fingerprint({text:'x+y'}),fingerprint({text:'x-y'}));assert.notEqual(fingerprint({uid:'a',text:'x'}),fingerprint({uid:'b',text:'x'}));assert.notEqual(fingerprint({image:'a'}),fingerprint({image:'b'}));});
test('image-only is valid; empty and forged fields rejected',()=>{const requestId='ba3159ed-e851-4322-85c5-407626bf2222';assert.equal(requestSchema.safeParse({requestId,imagePath:`private/a/questions/${requestId}/a.jpg`}).success,true);assert.equal(requestSchema.safeParse({requestId,text:'  '}).success,false);assert.equal(requestSchema.safeParse({requestId,text:'x',uid:'forged'}).success,false);});
test('invalid quiz keys and duplicate options cannot publish',()=>{const good={prompt:'1+1?',options:['1','2'],correctIndex:1,explanation:'1+1=2'};assert.equal(quizSchema.safeParse({questions:Array(5).fill(good)}).success,true);for(const bad of [{...good,correctIndex:2},{...good,correctIndex:-1},{...good,options:['2','2']}])assert.equal(quizSchema.safeParse({questions:Array(5).fill(bad)}).success,false);});
test('clarification must explain what is missing',()=>{const base={subject:'OTHER',difficulty:'BASIC',needsClarification:true,clarification:'',answer:'',steps:[],formulas:[],concepts:[],keyPoints:[],commonMistakes:[],alternativeApproaches:[],followUpQuestions:[]};assert.equal(solutionSchema.safeParse(base).success,false);assert.equal(solutionSchema.safeParse({...base,clarification:'Hãy gửi ảnh rõ hơn.'}).success,true);});
