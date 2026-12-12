import { createHash } from 'node:crypto';
import { z } from 'zod';

export const subjects = ['MATHEMATICS','PHYSICS','CHEMISTRY','BIOLOGY','HISTORY','GEOGRAPHY','LITERATURE','ENGLISH','COMPUTER_SCIENCE','ECONOMICS','OTHER'] as const;
export const levels = ['MIDDLE_SCHOOL','HIGH_SCHOOL','UNIVERSITY'] as const;
export const styles = ['CONCISE','DETAILED','STEP_BY_STEP'] as const;
export const profileSchema = z.object({displayName:z.string().trim().min(1).max(80),educationLevel:z.enum(levels),explanationStyle:z.enum(styles),subjects:z.array(z.enum(subjects)).min(1).max(11),onboardingCompleted:z.literal(true)}).strict();
export const requestSchema = z.object({requestId:z.string().uuid(),text:z.string().max(8000).default(''),imagePath:z.string().max(300).nullable().default(null),subjectHint:z.enum(subjects).nullable().default(null),parentId:z.string().uuid().nullable().default(null),mode:z.enum(['answer','simplify','alternative']).default('answer')}).strict().refine(v=>v.text.trim().length>0 || v.imagePath!==null,{message:'Cần câu hỏi hoặc ảnh.'});
export const solutionSchema = z.object({subject:z.enum(subjects),difficulty:z.enum(['BASIC','INTERMEDIATE','ADVANCED']),needsClarification:z.boolean(),clarification:z.string().max(2000),answer:z.string().max(16000),steps:z.array(z.string().max(3000)).max(20),formulas:z.array(z.string().max(1500)).max(15),concepts:z.array(z.string().max(1500)).max(15),keyPoints:z.array(z.string().max(1500)).max(15),commonMistakes:z.array(z.string().max(1500)).max(15),alternativeApproaches:z.array(z.string().max(3000)).max(5),followUpQuestions:z.array(z.string().max(1000)).max(5)}).strict().superRefine((v,c)=>{if(v.needsClarification && !v.clarification.trim())c.addIssue({code:'custom',message:'Missing clarification'});if(!v.needsClarification&&!v.answer.trim())c.addIssue({code:'custom',message:'Missing answer'});});
export const quizSchema = z.object({questions:z.array(z.object({prompt:z.string().min(1).max(3000),options:z.array(z.string().min(1).max(1500)).min(2).max(6),correctIndex:z.number().int().min(0),explanation:z.string().min(1).max(3000)}).strict().superRefine((v,c)=>{if(v.correctIndex>=v.options.length||new Set(v.options).size!==v.options.length)c.addIssue({code:'custom',message:'Invalid quiz options'});})).length(5)}).strict();
export type Solution=z.infer<typeof solutionSchema>;
export function fingerprint(input:unknown) {return createHash('sha256').update(JSON.stringify(input),'utf8').digest('hex');}
export function fold(value:string){return value.normalize('NFD').replace(/[\u0300-\u036f]/g,'').replace(/đ/g,'d').replace(/Đ/g,'D').toLowerCase().trim();}
export function dayPeriod(now=new Date()) {
  const local=new Date(now.getTime()+7*3600_000);
  const day=local.toISOString().slice(0,10);
  return {id:day,resetAt:Date.parse(`${day}T00:00:00+07:00`)+86400_000};
}
export function accuracy(correct:number,answered:number){if(correct<0||answered<0||correct>answered)throw new Error('Invalid progress');return answered===0?null:correct/answered*100;}
export function learningRewards(uniqueQuestions:number,correctAnswers:number,completedQuizzes:number){
  const xp=Math.max(0,uniqueQuestions)*10+Math.max(0,correctAnswers)*2+Math.max(0,completedQuizzes)*20;
  const badges=[
    {id:'first-question',name:'Khởi đầu ham học',earned:uniqueQuestions>=1},
    {id:'ten-questions',name:'Nhà khám phá',earned:uniqueQuestions>=10},
    {id:'first-quiz',name:'Chinh phục bài đầu',earned:completedQuizzes>=1},
    {id:'five-quizzes',name:'Bền bỉ luyện tập',earned:completedQuizzes>=5},
    {id:'twenty-correct',name:'Hiểu chắc kiến thức',earned:correctAnswers>=20},
  ];
  return {xp,level:1+Math.floor(xp/100),nextLevelXp:(1+Math.floor(xp/100))*100,badges};
}
export function inactiveAt(lastActiveAt:number|null,days:number,asOf:number){return lastActiveAt!==null && lastActiveAt<asOf-days*86400_000;}
export function canReserve(used:number,reserved:number,limit:number){return used>=0&&reserved>=0&&limit>=0&&used+reserved<limit;}
export function normalizedError(code:unknown){
  const value=String(code);
  if(value.includes('429'))return 'AI đang quá tải hoặc hết ngân sách. Vui lòng thử sau.';
  return 'Chưa thể tạo lời giải. Hãy kiểm tra trạng thái trước khi gửi yêu cầu mới.';
}
