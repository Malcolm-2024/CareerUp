"""Final-project integration checks. Run only against an isolated demo installation."""
import json,os,sys,urllib.request,urllib.error,uuid
os.environ.setdefault('CAREERUP_URL','http://127.0.0.1:8086')
from test_api import Client,BASE
checks=0
def expect(value,label):
 global checks
 assert value,label
 checks+=1;print('PASS',label)
def post(c,path,body,csrf=True):
 headers={'Content-Type':'application/json','Idempotency-Key':str(uuid.uuid4())}
 if csrf:
  _,t=c.call('/api/auth/csrf');headers[t['headerName']]=t['token']
 try:
  with c.opener.open(urllib.request.Request(BASE+path,data=json.dumps(body).encode(),headers=headers)) as r:return r.status,json.load(r)
 except urllib.error.HTTPError as e:return e.code,json.load(e)
def main():
 clients={}
 for role in ['student','recruiter','company','advisor','admin']:
  c=Client();expect(c.login(role)[0]==200,role+' login');clients[role]=c
 s,r,c,a,admin=[clients[x] for x in ['student','recruiter','company','advisor','admin']]
 allowed={'student':['profile','jobs','portfolio','applications','invitations','notifications','messages','contacts','skills','saved','recommendations'], 'recruiter':['profile','jobs','applications','invitations','notifications','messages','contacts','company','shortlist','recruiting'], 'company':['company','showcase','team','engagement','company-posts','messages','notifications'], 'advisor':['activity','recommendations','messages','notifications'], 'admin':['companies','reports','content','analytics','settings','categories']}
 for who,routes in allowed.items():
  for path in routes:
   code,data=clients[who].call('/api/final/'+path);expect(code==200,who+' reads '+path+' '+str(data)[:160] if code!=200 else who+' reads '+path)
 expect(s.call('/api/final/companies')[0]==403,'Student denied company administration')
 expect(c.call('/api/final/applications')[0]==403,'Company representative denied applicant records')
 expect(a.call('/api/final/candidates/9101')[0]==403,'Advisor cannot use recruiter portfolio route')
 code,data=post(s,'/api/final/profile',{'name':'','bio':'x'});expect(code==400,'Blank profile name rejected')
 expect(post(s,'/api/final/profile',{'name':'Nia Williams','school':'Florida A&M University','grad_year':'2026','major_id':'5','bio':'Building useful applications.','interests':'Enterprise applications'})[0]==200,'Profile saved')
 expect(s.call('/api/final/profile')[1]['bio']=='Building useful applications.','Profile reloaded from MySQL')
 code,created=post(r,'/api/recruiter/jobs',{'title':'Integration opportunity '+uuid.uuid4().hex[:8],'description':'A test opportunity for the isolated final-project database.','location':'Tallahassee','employmentType':'INTERNSHIP','deadline':''});expect(code==200,'Recruiter publishes opportunity')
 code,project=post(s,'/api/student/posts',{'title':'Integration project '+uuid.uuid4().hex[:8],'description':'Test portfolio content in the isolated final-project installation.','mediaType':'IMAGE','url':BASE+'/media/campus.svg'});expect(code==200,'Student publishes project')
 jobs=s.call('/api/final/jobs')[1];portfolio=s.call('/api/final/portfolio')[1]
 expect(bool(jobs) and bool(portfolio),'Live opportunities and portfolio available')
 job=created['id'];pid=project['id']
 expect(post(s,'/api/final/applications',{'jobId':job,'postIds':[]})[0]==400,'Application requires portfolio evidence')
 expect(post(s,'/api/final/applications',{'jobId':job,'postIds':[999999]})[0]==400,'Foreign or missing portfolio rejected')
 code,data=post(s,'/api/final/applications',{'jobId':job,'postIds':[pid]});expect(code==200,'Portfolio application saved '+str(data));app=data['id']
 expect(post(s,'/api/final/applications',{'jobId':job,'postIds':[pid]})[0]==400,'Duplicate application rejected')
 expect(any(x['id']==app and x['projects'] for x in r.call('/api/final/applications')[1]),'Recruiter sees attached portfolio titles')
 expect(post(r,f'/api/final/applications/{app}/status',{'status':'INTERVIEW'})[0]==200,'Recruiter records interview stage')
 expect(any(x['id']==app and x['status']=='INTERVIEW' for x in s.call('/api/final/applications')[1]),'Student sees saved recruiter decision')
 expect(post(s,f'/api/final/applications/{app}/status',{'status':'OFFERED'})[0]==403,'Student cannot decide own application')
 expect(post(r,'/api/final/invitations',{'jobId':job,'studentId':102,'message':'Your portfolio fits this opportunity.'})[0]==200,'Recruiter sends invitation')
 expect(post(r,'/api/final/invitations',{'jobId':job,'studentId':102,'message':'Duplicate'})[0]==400,'Duplicate invitation rejected')
 expect(post(r,'/api/final/messages',{'receiverId':9101,'content':'Please review your interview invitation.'})[0]==200,'Recruiter sends message')
 expect(any('interview invitation' in x['content'] for x in s.call('/api/final/messages')[1]),'Student retrieves incoming message')
 expect(post(s,'/api/final/messages',{'receiverId':9102,'content':'Thank you. I am interested.'})[0]==200,'Student replies')
 expect(post(a,'/api/final/messages',{'receiverId':9107,'content':'Should be denied.'})[0]==403,'Advisor cannot message unassigned student')
 expect(post(s,'/api/final/messages',{'receiverId':9102,'content':'   '})[0]==400,'Blank message rejected')
 expect(post(s,'/api/final/messages',{'receiverId':9102,'content':'No token'},csrf=False)[0]==403,'New writes require CSRF')
 expect(post(a,'/api/final/recommendations',{'studentId':9101,'kind':'CONTENT','content':'Highlight the project outcomes and your individual contribution.'})[0]==200,'Advisor portfolio recommendation saved')
 expect(post(a,'/api/final/recommendations',{'studentId':9101,'kind':'OPPORTUNITY','jobId':job,'content':'Review this opening and compare its requirements.'})[0]==200,'Advisor opportunity recommendation saved')
 expect(len(s.call('/api/final/recommendations')[1])>=2,'Student sees advisor recommendations')
 expect(post(a,'/api/final/recommendations',{'studentId':9107,'kind':'CONTENT','content':'Denied'})[0]==403,'Recommendation assignment enforced')
 expect(post(s,f'/api/final/social/{pid}',{'type':'COMMENT','content':'A useful project example.'})[0]==200,'Comment saved')
 expect(any(x['content']=='A useful project example.' for x in s.call(f'/api/final/social/{pid}')[1]['comments']),'Saved comment retrieved')
 expect(post(s,f'/api/final/social/{pid}',{'type':'LIKE'})[0]==200,'Like saved')
 expect(s.call(f'/api/final/social/{pid}')[1]['liked'],'Like state persists')
 expect(post(s,f'/api/final/social/{pid}',{'type':'SAVE'})[0]==200,'Project saved')
 expect(any(x['id']==pid for x in s.call('/api/final/saved')[1]),'Saved projects retrieved')
 expect(post(r,'/api/final/shortlist/9101',{})[0]==200,'Candidate shortlisted')
 expect(any(x['id']==9101 for x in r.call('/api/final/shortlist')[1]),'Shortlist persists')
 expect(r.call('/api/final/candidates/9101')[1]['posts'],'Recruiter reviews published portfolio media')
 expect(s.call('/api/final/notifications')[1],'Workflow notifications created')
 expect(post(s,'/api/final/notifications/read',{})[0]==200,'Notifications marked read')
 expect(all(x['is_read'] for x in s.call('/api/final/notifications')[1]),'Read state persists')
 email='final-test-'+uuid.uuid4().hex[:8]+'@example.test';anonymous=Client()
 expect(post(anonymous,'/api/auth/register',{'name':'Final Test Student','email':email,'password':'CareerUpTesting123!','role':'STUDENT'})[0]==200,'Student account registration')
 expect(anonymous.call('/api/auth/login',{'email':email,'password':'CareerUpTesting123!'})[0]==200,'Registered student can sign in')
 expect(post(Client(),'/api/auth/register',{'name':'Bad admin','email':'bad@example.test','password':'CareerUpTesting123!','role':'ADMIN'})[0]==400,'Administrator self-registration rejected')
 expect(post(s,f'/api/final/portfolio/{pid}/details',{'companyId':1,'skillIds':[4]})[0]==200,'Student tags company and standardized project skill')
 requests=c.call('/api/company/requests?status=PENDING&size=50')[1]['items'];expect(any(x['id']==pid for x in requests),'Company receives new collaboration request')
 other=Client();other.login('other-company')
 expect(post(other,f'/api/company/requests/{pid}/decision',{'decision':'APPROVED'})[0] in (403,404,409),'Another company cannot verify the project')
 expect(post(c,f'/api/company/requests/{pid}/decision',{'decision':'APPROVED'})[0]==200,'Correct company approves collaboration')
 expect(post(c,f'/api/final/showcase/{pid}',{'show':True})[0]==200,'Company selects verified project for showcase')
 expect(any('Integration project' in (x.get('showcased_work') or '') for x in s.call('/api/final/discover-companies')[1]),'Verified showcase visible on company discovery page')
 expect(post(c,'/api/final/company',{'name':'Delta Air Lines','description':'Connecting people and opportunities.','website':'https://www.delta.com','locations':'Atlanta and Tallahassee','culture':'Teamwork and thoughtful design.'})[0]==200,'Company profile updated')
 expect(post(c,'/api/final/company-posts',{'title':'Meet our student program','description':'Explore how students contribute through internships.','url':'https://example.com/team.jpg','mediaType':'IMAGE'})[0]==200,'Company publishes media post')
 expect(post(admin,'/api/final/categories',{'kind':'skills','name':'Test skill '+uuid.uuid4().hex[:8]})[0]==200,'Administrator creates standardized skill')
 expect(post(s,'/api/final/categories',{'kind':'skills','name':'Denied'})[0]==403,'Student cannot administer categories')
 expect(post(s,'/api/final/reports',{'targetType':'POST','targetId':pid,'reason':'Please review attribution in this demo example.'})[0]==200,'User reports available content')
 reports=admin.call('/api/final/reports')[1];report=next(x for x in reports if x['target_id']==pid)
 expect(post(admin,f'/api/final/reports/{report["id"]}',{'status':'RESOLVED','action':'Reviewed attribution with the author.'})[0]==200,'Administrator records report resolution')
 expect(post(admin,'/api/final/content',{'id':pid,'kind':'POST','status':'HIDDEN'})[0]==200,'Administrator hides reported project')
 expect(s.call(f'/api/final/social/{pid}')[0]==400,'Hidden project no longer accepts social interaction')
 expect(post(admin,'/api/final/content',{'id':pid,'kind':'POST','status':'PUBLISHED'})[0]==200,'Administrator restores project')
 expect(post(admin,'/api/final/content',{'id':job,'kind':'JOB','status':'CLOSED'})[0]==200,'Administrator closes opportunity')
 expect(not any(x['id']==job for x in s.call('/api/final/jobs')[1]),'Closed opportunity removed from application choices')
 expect(post(admin,'/api/final/settings',{'key':'support_message','value':'Contact CareerUp support through Messages.'})[0]==200,'Administrator saves allowed platform text')
 expect(post(admin,'/api/final/settings',{'key':'database_password','value':'Denied'})[0]==400,'Arbitrary system settings blocked')
 print('ALL',checks,'FINAL WORKFLOW CHECKS PASSED')
if __name__=='__main__':main()

