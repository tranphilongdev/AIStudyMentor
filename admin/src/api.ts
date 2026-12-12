import { initializeApp } from 'firebase/app';
import { getAuth,connectAuthEmulator } from 'firebase/auth';
import { getFunctions,connectFunctionsEmulator,httpsCallable } from 'firebase/functions';
const cloud=import.meta.env.VITE_MENTOR_CLOUD==='true';
if(cloud&&(!import.meta.env.VITE_FIREBASE_PROJECT_ID||!import.meta.env.VITE_FIREBASE_API_KEY))throw new Error('Thiếu cấu hình Firebase công khai cho môi trường cloud.');
const app=initializeApp(cloud?{apiKey:import.meta.env.VITE_FIREBASE_API_KEY,projectId:import.meta.env.VITE_FIREBASE_PROJECT_ID,authDomain:import.meta.env.VITE_FIREBASE_AUTH_DOMAIN,appId:import.meta.env.VITE_FIREBASE_APP_ID}:{apiKey:'demo-emulator-key',projectId:'demo-ai-study-mentor',authDomain:'localhost',appId:'mentor-admin-local'});
export const auth=getAuth(app);
const functions=getFunctions(app,import.meta.env.VITE_FUNCTIONS_REGION||'us-central1');
if(!cloud){connectAuthEmulator(auth,'http://127.0.0.1:9099',{disableWarnings:true});connectFunctionsEmulator(functions,'127.0.0.1',5001);}
export const environment=cloud?'Môi trường cloud':'Môi trường phát triển';
export async function api<T>(name:string,data:unknown={}):Promise<T>{return (await httpsCallable<unknown,T>(functions,name)(data)).data;}
export interface UserRow{id:string;uid?:string;displayName:string;email:string;status:'active'|'blocked';lastActiveAt:number|null;createdAt:number;dailyLimit:number|null;version?:number;usage?:{used:number;reserved:number}}
export interface Cursor{value:string|number;id:string}
export interface UserPage{users:UserRow[];nextCursor:Cursor|null}
export interface Dashboard{accounts:number;dau:number;wau:number;mau:number;day:string;dailyLimit:number;metrics:Record<string,number>}
export function message(error:unknown){
 const code=typeof error==='object'&&error!==null&&'code' in error?String(error.code):'';
 const authMessages:Record<string,string>={
  'auth/invalid-credential':'Email hoặc mật khẩu chưa đúng. Hãy nhập lại, không dùng mật khẩu tự điền cũ.',
  'auth/wrong-password':'Mật khẩu chưa đúng. Hãy nhập lại, không dùng mật khẩu tự điền cũ.',
  'auth/user-not-found':cloud?'Tài khoản chưa tồn tại. Liên hệ người quản trị.':'Chưa có tài khoản trong emulator. Chạy node scripts/seed-emulator.mjs rồi đăng nhập lại.',
  'auth/network-request-failed':cloud?'Không kết nối được Firebase. Kiểm tra kết nối mạng.':'Không kết nối được Auth Emulator tại 127.0.0.1:9099. Khởi động pnpm emulators rồi thử lại.',
  'auth/invalid-email':'Địa chỉ email chưa hợp lệ.',
  'auth/too-many-requests':'Đăng nhập quá nhiều lần. Chờ một lúc rồi thử lại.',
  'auth/user-disabled':'Tài khoản đã bị vô hiệu hóa. Liên hệ người quản trị.',
 };
 if(authMessages[code])return authMessages[code];
 if(code.startsWith('auth/'))return `Chưa đăng nhập được (${code}).`;
 if(error instanceof Error)return error.message.replace(/^Firebase:\s*/,'');
 return 'Không thực hiện được thao tác. Hãy thử lại.';
}
export const date=(value:number|null|undefined)=>value?new Intl.DateTimeFormat('vi-VN',{dateStyle:'medium',timeStyle:'short',timeZone:'Asia/Bangkok'}).format(value):'Chưa từng hoạt động';
