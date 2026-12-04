package io.careerup;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/** Final workflows. Every private query is scoped to the authenticated account. */
@RestController
@RequestMapping("/api/final")
public class FinalController {
  private final JdbcTemplate db;
  public FinalController(JdbcTemplate db) { this.db=db; }
  private ResponseStatusException bad(String message) {return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
  private void role(SecurityConfig.Account a,String... roles) {
    String r=db.queryForObject("SELECT role FROM users WHERE id=?",String.class,a.id);
    if(!Arrays.asList(roles).contains(r))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"This action is not available for your role.");
  }
  private String text(Map<String,Object> b,String key,int max,boolean required) {
    String v=Objects.toString(b.get(key),"").strip();
    if(required&&v.isEmpty())throw bad("Please enter "+key+".");
    if(v.length()>max)throw bad(key+" must be "+max+" characters or fewer.");
    return v;
  }
  private long number(Object v) {try{return Long.parseLong(Objects.toString(v,""));}catch(Exception e){throw bad("Choose a valid record.");}}
  private long company(SecurityConfig.Account a) {
    var rows=db.queryForList("SELECT u.company_id FROM users u JOIN companies c ON c.id=u.company_id WHERE u.id=? AND c.status='ACTIVE'",a.id);
    if(rows.isEmpty())throw bad("Your account needs an active, approved company. Contact an administrator.");return ((Number)rows.get(0).get("company_id")).longValue();
  }
  private void notify(long user,String type,String ref,long id) {
    db.update("INSERT INTO notifications(user_id,type,reference_type,reference_id) VALUES(?,?,?,?)",user,type,ref,id);
  }
  @GetMapping("/profile")
  Map<String,Object> profile(@AuthenticationPrincipal SecurityConfig.Account a) {
    return db.queryForMap("SELECT id,name,email,role,school,organization,grad_year,bio,interests,photo_url,phone,major_id FROM users WHERE id=?",a.id);
  }
  @PostMapping("/profile") @Transactional
  Map<String,Object> profile(@RequestBody Map<String,Object> b,@AuthenticationPrincipal SecurityConfig.Account a) {
    String name=text(b,"name",150,true),school=text(b,"school",255,false),bio=text(b,"bio",3000,false);
    String year=text(b,"grad_year",4,false);Integer y=year.isEmpty()?null:(int)number(year);
    if(y!=null&&(y<1950||y>2100))throw bad("Enter a graduation year between 1950 and 2100.");
    String photo=text(b,"photo_url",2048,false);
    if(!photo.isEmpty()&&!photo.matches("https://[^\\s]+"))throw bad("Photo link must be a public HTTPS address.");
    String major=text(b,"major_id",15,false);Long majorId=major.isEmpty()?null:number(major);
    if(majorId!=null&&db.queryForObject("SELECT COUNT(*) FROM majors WHERE id=? AND is_active=TRUE",Integer.class,majorId)!=1)throw bad("Choose an active major.");
    db.update("UPDATE users SET name=?,school=?,bio=?,grad_year=?,interests=?,organization=?,phone=?,photo_url=?,major_id=? WHERE id=?",name,school,bio,y,text(b,"interests",3000,false),text(b,"organization",255,false),text(b,"phone",30,false),photo,majorId,a.id);
    return Map.of("message","Profile saved.");
  }
  @GetMapping("/jobs")
  List<Map<String,Object>> jobs(@RequestParam(defaultValue="") String q) {
    if(q.length()>150)throw bad("Search must be 150 characters or fewer.");
    return db.queryForList("SELECT j.*,c.name company FROM jobs j JOIN companies c ON c.id=j.company_id WHERE j.status='PUBLISHED' AND (j.deadline IS NULL OR j.deadline>=CURRENT_DATE) AND (j.title LIKE ? OR j.description LIKE ?) ORDER BY j.created_at DESC,j.id DESC LIMIT 100","%"+q+"%","%"+q+"%");
  }
  @GetMapping("/portfolio")
  List<Map<String,Object>> portfolio(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"STUDENT");return db.queryForList("SELECT id,title,description,verification_status,status,(SELECT pm.url FROM post_media pm WHERE pm.post_id=posts.id ORDER BY pm.sort_order,pm.id LIMIT 1) media_url,(SELECT pm.media_type FROM post_media pm WHERE pm.post_id=posts.id ORDER BY pm.sort_order,pm.id LIMIT 1) media_type FROM posts WHERE author_id=? AND post_type='PORTFOLIO' AND status='PUBLISHED' ORDER BY created_at DESC",a.id);
  }
  @PostMapping("/applications") @Transactional
  Map<String,Object> apply(@RequestBody Map<String,Object> b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"STUDENT");long job=number(b.get("jobId"));
    var j=db.queryForList("SELECT id,posted_by FROM jobs WHERE id=? AND status='PUBLISHED' AND (deadline IS NULL OR deadline>=CURRENT_DATE) FOR UPDATE",job);
    if(j.isEmpty())throw bad("This opportunity is no longer accepting applications.");
    if(db.queryForObject("SELECT COUNT(*) FROM applications WHERE job_id=? AND student_id=?",Integer.class,job,a.id)>0)throw bad("You have already applied for this opportunity.");
    if(!(b.get("postIds") instanceof List<?> ids)||ids.isEmpty()||ids.size()>10)throw bad("Choose between one and ten portfolio projects.");
    var unique=new LinkedHashSet<Long>();
    for(Object id:ids){long p=number(id);if(db.queryForObject("SELECT COUNT(*) FROM posts WHERE id=? AND author_id=? AND status='PUBLISHED' AND post_type='PORTFOLIO'",Integer.class,p,a.id)!=1)throw bad("Choose only your own published portfolio projects.");unique.add(p);}
    db.update("INSERT INTO applications(job_id,student_id) VALUES(?,?)",job,a.id);
    long id=db.queryForObject("SELECT id FROM applications WHERE job_id=? AND student_id=?",Long.class,job,a.id);
    for(long p:unique)db.update("INSERT INTO application_posts(application_id,post_id) VALUES(?,?)",id,p);
    notify(((Number)j.get(0).get("posted_by")).longValue(),"New application","APPLICATION",id);
    return Map.of("id",id,"message","Application submitted.");
  }
  @GetMapping("/applications")
  List<Map<String,Object>> applications(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"STUDENT","RECRUITER");
    boolean student=db.queryForObject("SELECT role FROM users WHERE id=?",String.class,a.id).equals("STUDENT");
    return db.queryForList("SELECT a.id,a.status,a.student_id,j.id job_id,j.title,u.name student,c.name company,a.submitted_at,"+(student?"NULL":"a.recruiter_notes")+" notes,(SELECT GROUP_CONCAT(p.title SEPARATOR ', ') FROM application_posts ap JOIN posts p ON p.id=ap.post_id WHERE ap.application_id=a.id) projects FROM applications a JOIN jobs j ON j.id=a.job_id JOIN users u ON u.id=a.student_id JOIN companies c ON c.id=j.company_id WHERE "+(student?"a.student_id=?":"j.company_id=?")+" ORDER BY a.submitted_at DESC,a.id DESC LIMIT 100",student?a.id:company(a));
  }
  @PostMapping("/applications/{id}/status") @Transactional
  Map<String,Object> applicationStatus(@PathVariable long id,@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"RECRUITER");String status=text(b,"status",30,true);
    if(!Set.of("IN_REVIEW","INTERVIEW","OFFERED","REJECTED").contains(status))throw bad("Choose a valid application status.");
    var rows=db.queryForList("SELECT a.student_id FROM applications a JOIN jobs j ON j.id=a.job_id WHERE a.id=? AND j.company_id=? FOR UPDATE",id,company(a));
    if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Application not found.");
    db.update("UPDATE applications SET status=?,recruiter_notes=? WHERE id=?",status,text(b,"notes",3000,false),id);
    notify(((Number)rows.get(0).get("student_id")).longValue(),"Application status: "+status,"APPLICATION",id);
    return Map.of("message","Application updated.");
  }
  @GetMapping("/invitations")
  List<Map<String,Object>> invitations(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"STUDENT","RECRUITER");boolean student=db.queryForObject("SELECT role FROM users WHERE id=?",String.class,a.id).equals("STUDENT");
    return db.queryForList("SELECT i.*,j.title,u.name student FROM invitations i JOIN jobs j ON j.id=i.job_id JOIN users u ON u.id=i.student_id WHERE "+(student?"i.student_id=?":"i.recruiter_id=?")+" ORDER BY i.created_at DESC LIMIT 100",a.id);
  }
  @PostMapping("/invitations") @Transactional
  Map<String,Object> invite(@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"RECRUITER");long job=number(b.get("jobId")),student=number(b.get("studentId"));
    if(db.queryForObject("SELECT COUNT(*) FROM jobs WHERE id=? AND company_id=? AND status='PUBLISHED' AND (deadline IS NULL OR deadline>=CURRENT_DATE)",Integer.class,job,company(a))!=1)throw bad("Choose an open opportunity belonging to your company.");
    if(db.queryForObject("SELECT COUNT(*) FROM users WHERE id=? AND role='STUDENT' AND status='ACTIVE'",Integer.class,student)!=1)throw bad("Choose an active student.");
    if(db.queryForObject("SELECT COUNT(*) FROM invitations WHERE job_id=? AND student_id=?",Integer.class,job,student)>0)throw bad("This student already has an invitation for this opportunity.");
    db.update("INSERT INTO invitations(job_id,student_id,recruiter_id,message) VALUES(?,?,?,?)",job,student,a.id,text(b,"message",2000,true));
    notify(student,"Invitation to apply","JOB",job);return Map.of("message","Invitation sent.");
  }
  @GetMapping("/notifications")
  List<Map<String,Object>> notifications(@AuthenticationPrincipal SecurityConfig.Account a) {
    return db.queryForList("SELECT id,type,reference_type,reference_id,is_read,created_at FROM notifications WHERE user_id=? ORDER BY created_at DESC,id DESC LIMIT 100",a.id);
  }
  @PostMapping("/notifications/read")
  Map<String,Object> read(@AuthenticationPrincipal SecurityConfig.Account a) {db.update("UPDATE notifications SET is_read=TRUE WHERE user_id=?",a.id);return Map.of("message","Notifications marked as read.");}
  @GetMapping("/contacts")
  List<Map<String,Object>> contacts(@AuthenticationPrincipal SecurityConfig.Account a) {
    String own=db.queryForObject("SELECT role FROM users WHERE id=?",String.class,a.id);
    if(own.equals("COMPANY_REP"))return db.queryForList("SELECT id,name,role FROM users WHERE status='ACTIVE' AND role='ADMIN' ORDER BY name LIMIT 100");
    if(own.equals("ADMIN"))return db.queryForList("SELECT id,name,role FROM users WHERE status='ACTIVE' AND id<>? ORDER BY name LIMIT 100",a.id);
    if(own.equals("RECRUITER"))return db.queryForList("SELECT id,name,role FROM users WHERE status='ACTIVE' AND role IN ('STUDENT','ADMIN') ORDER BY name LIMIT 100");
    if(own.equals("CAREER_ADVISOR"))return db.queryForList("SELECT id,name,role FROM users WHERE status='ACTIVE' AND (role='ADMIN' OR id IN (SELECT student_id FROM advisor_students WHERE advisor_id=? AND status='ACTIVE')) ORDER BY name LIMIT 100",a.id);
    return db.queryForList("SELECT id,name,role FROM users WHERE status='ACTIVE' AND id<>? AND role IN ('RECRUITER','CAREER_ADVISOR','ADMIN') ORDER BY name LIMIT 100",a.id);
  }
  @GetMapping("/messages")
  List<Map<String,Object>> messages(@AuthenticationPrincipal SecurityConfig.Account a) {
    return db.queryForList("SELECT m.id,m.sender_id,m.receiver_id,m.content,m.created_at,s.name sender,r.name receiver FROM messages m JOIN users s ON s.id=m.sender_id JOIN users r ON r.id=m.receiver_id WHERE (m.sender_id=? OR m.receiver_id=?) AND m.status<>'DELETED' ORDER BY m.created_at DESC,m.id DESC LIMIT 100",a.id,a.id);
  }
  @PostMapping("/messages") @Transactional
  Map<String,Object> send(@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    long receiver=number(b.get("receiverId"));String content=text(b,"content",3000,true);
    if(receiver==a.id)throw bad("Choose another person to message.");
    var rows=db.queryForList("SELECT role FROM users WHERE id=? AND status='ACTIVE'",receiver);
    if(rows.isEmpty())throw bad("This recipient is unavailable.");
    String senderRole=db.queryForObject("SELECT role FROM users WHERE id=?",String.class,a.id),recipientRole=(String)rows.get(0).get("role");
    boolean permitted=senderRole.equals("ADMIN")||recipientRole.equals("ADMIN")||senderRole.equals("RECRUITER")&&recipientRole.equals("STUDENT")||senderRole.equals("STUDENT")&&recipientRole.equals("RECRUITER");
    if(senderRole.equals("CAREER_ADVISOR")&&recipientRole.equals("STUDENT"))permitted=db.queryForObject("SELECT COUNT(*) FROM advisor_students WHERE advisor_id=? AND student_id=? AND status='ACTIVE'",Integer.class,a.id,receiver)>0;
    if(senderRole.equals("STUDENT")&&recipientRole.equals("CAREER_ADVISOR"))permitted=db.queryForObject("SELECT COUNT(*) FROM advisor_students WHERE advisor_id=? AND student_id=? AND status='ACTIVE'",Integer.class,receiver,a.id)>0;
    if(!permitted)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Messaging is limited to recruiting, assigned advising, and platform support.");
    db.update("INSERT INTO messages(sender_id,receiver_id,content) VALUES(?,?,?)",a.id,receiver,content);notify(receiver,"New message","USER",a.id);return Map.of("message","Message sent.");
  }

  @GetMapping("/company")
  Map<String,Object> companyProfile(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"COMPANY_REP","RECRUITER");return db.queryForMap("SELECT id,name,description,website,locations,culture,logo_url,industry_id,status,is_verified FROM companies WHERE id=?",company(a));
  }
  @PostMapping("/company") @Transactional
  Map<String,Object> companySave(@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"COMPANY_REP");String website=text(b,"website",2048,false);
    if(!website.isEmpty()&&!website.matches("https?://[^\\s]+"))throw bad("Website must start with https:// or http://.");
    String logo=text(b,"logo_url",2048,false);if(!logo.isEmpty()&&!logo.matches("https://[^\\s]+"))throw bad("Logo link must use HTTPS.");String industry=text(b,"industry_id",15,false);Long industryId=industry.isEmpty()?null:number(industry);
    if(industryId!=null&&db.queryForObject("SELECT COUNT(*) FROM industries WHERE id=? AND is_active=TRUE",Integer.class,industryId)!=1)throw bad("Choose an active industry.");
    db.update("UPDATE companies SET name=?,description=?,website=?,locations=?,culture=?,logo_url=?,industry_id=? WHERE id=?",text(b,"name",255,true),text(b,"description",5000,true),website,text(b,"locations",2000,false),text(b,"culture",5000,false),logo,industryId,company(a));
    return Map.of("message","Company profile saved.");
  }
  @GetMapping("/showcase")
  List<Map<String,Object>> showcase(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"COMPANY_REP");return db.queryForList("SELECT p.id,p.title,p.description,p.is_showcased,u.name student FROM posts p JOIN users u ON u.id=p.author_id WHERE p.company_id=? AND p.verification_status='APPROVED' AND p.status='PUBLISHED' ORDER BY p.created_at DESC",company(a));
  }
  @PostMapping("/showcase/{id}")
  Map<String,Object> showcaseSave(@PathVariable long id,@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"COMPANY_REP");boolean show=Boolean.TRUE.equals(b.get("show"));
    if(db.update("UPDATE posts SET is_showcased=? WHERE id=? AND company_id=? AND verification_status='APPROVED' AND status='PUBLISHED'",show,id,company(a))!=1)throw bad("Choose an approved collaboration belonging to your company.");
    return Map.of("message","Showcase updated.");
  }
  @GetMapping("/team")
  List<Map<String,Object>> team(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"COMPANY_REP");return db.queryForList("SELECT id,name,email,status FROM users WHERE company_id=? AND role='RECRUITER' ORDER BY name",company(a));
  }
  @GetMapping("/engagement")
  List<Map<String,Object>> engagement(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"COMPANY_REP");long c=company(a);
    return List.of(Map.of("id",1,"title","Verified collaborations","value",db.queryForObject("SELECT COUNT(*) FROM posts WHERE company_id=? AND verification_status='APPROVED' AND status='PUBLISHED'",Long.class,c)),Map.of("id",2,"title","Published opportunities","value",db.queryForObject("SELECT COUNT(*) FROM jobs WHERE company_id=? AND status='PUBLISHED'",Long.class,c)),Map.of("id",3,"title","Applications received","value",db.queryForObject("SELECT COUNT(*) FROM applications a JOIN jobs j ON j.id=a.job_id WHERE j.company_id=?",Long.class,c)));
  }
  @GetMapping("/activity")
  List<Map<String,Object>> activity(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"CAREER_ADVISOR");return db.queryForList("SELECT u.id,u.name title,u.bio,u.grad_year,(SELECT COUNT(*) FROM posts p WHERE p.author_id=u.id AND p.status='PUBLISHED') portfolio_count,(SELECT COUNT(*) FROM applications ap WHERE ap.student_id=u.id) application_count,(SELECT COUNT(*) FROM invitations i WHERE i.student_id=u.id) invitation_count FROM users u JOIN advisor_students x ON x.student_id=u.id WHERE x.advisor_id=? AND x.status='ACTIVE' ORDER BY portfolio_count,application_count,u.name",a.id);
  }
  @GetMapping("/recommendations")
  List<Map<String,Object>> recommendations(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"CAREER_ADVISOR","STUDENT");String r=db.queryForObject("SELECT role FROM users WHERE id=?",String.class,a.id);
    return db.queryForList("SELECT n.id,n.content,n.kind,n.job_id,j.title opportunity,p.title project,u.name student FROM advisor_notes n JOIN users u ON u.id=n.student_id LEFT JOIN jobs j ON j.id=n.job_id LEFT JOIN posts p ON p.id=n.post_id WHERE "+(r.equals("STUDENT")?"n.student_id=?":"n.advisor_id=?")+" ORDER BY n.created_at DESC LIMIT 100",a.id);
  }
  @PostMapping("/recommendations") @Transactional
  Map<String,Object> recommend(@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"CAREER_ADVISOR");long student=number(b.get("studentId"));String kind=text(b,"kind",20,true),content=text(b,"content",3000,true);
    if(!Set.of("CONTENT","OPPORTUNITY").contains(kind))throw bad("Choose a portfolio or opportunity recommendation.");
    if(db.queryForObject("SELECT COUNT(*) FROM advisor_students WHERE advisor_id=? AND student_id=? AND status='ACTIVE'",Integer.class,a.id,student)!=1)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Choose one of your assigned students.");
    Long job=null;if(kind.equals("OPPORTUNITY")){job=number(b.get("jobId"));if(db.queryForObject("SELECT COUNT(*) FROM jobs WHERE id=? AND status='PUBLISHED' AND (deadline IS NULL OR deadline>=CURRENT_DATE)",Integer.class,job)!=1)throw bad("Choose an open opportunity.");}
    db.update("INSERT INTO advisor_notes(advisor_id,student_id,job_id,kind,content) VALUES(?,?,?,?,?)",a.id,student,job,kind,content);notify(student,"New advisor recommendation","USER",a.id);return Map.of("message","Recommendation sent.");
  }
  @GetMapping("/companies")
  List<Map<String,Object>> companies(@AuthenticationPrincipal SecurityConfig.Account a) {role(a,"ADMIN");return db.queryForList("SELECT id,name,description,status,is_verified FROM companies ORDER BY name LIMIT 100");}
  @PostMapping("/companies/{id}")
  Map<String,Object> companyState(@PathVariable long id,@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"ADMIN");String status=text(b,"status",20,true);if(!Set.of("ACTIVE","REJECTED","SUSPENDED").contains(status))throw bad("Choose a valid company status.");
    if(db.update("UPDATE companies SET status=?,is_verified=? WHERE id=?",status,status.equals("ACTIVE"),id)!=1)throw bad("Company not found.");return Map.of("message","Company updated.");
  }
  @GetMapping("/reports")
  List<Map<String,Object>> reports(@AuthenticationPrincipal SecurityConfig.Account a) {role(a,"ADMIN");return db.queryForList("SELECT id,target_type,target_id,reason,status,action_taken FROM reports ORDER BY created_at DESC LIMIT 100");}
  @PostMapping("/reports") @Transactional
  Map<String,Object> report(@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    String type=text(b,"targetType",20,true);long target=number(b.get("targetId"));
    String table=Map.of("POST","posts","JOB","jobs","COMPANY","companies","USER","users").get(type);
    if(table==null||db.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE id=?",Integer.class,target)!=1)throw bad("Choose an available post, opportunity, company, or account.");
    db.update("INSERT INTO reports(reporter_id,target_type,target_id,reason) VALUES(?,?,?,?)",a.id,type,target,text(b,"reason",2000,true));return Map.of("message","Report submitted for review.");
  }
  @PostMapping("/reports/{id}")
  Map<String,Object> resolve(@PathVariable long id,@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"ADMIN");String status=text(b,"status",20,true);if(!Set.of("REVIEWING","RESOLVED","DISMISSED").contains(status))throw bad("Choose a valid review status.");
    if(db.update("UPDATE reports SET status=?,action_taken=?,resolved_by=?,resolved_at=CURRENT_TIMESTAMP WHERE id=?",status,text(b,"action",3000,true),a.id,id)!=1)throw bad("Report not found.");return Map.of("message","Review recorded.");
  }
  @GetMapping("/content")
  List<Map<String,Object>> content(@AuthenticationPrincipal SecurityConfig.Account a) {role(a,"ADMIN");return db.queryForList("SELECT id,title,status,'POST' kind FROM posts UNION ALL SELECT id,title,status,'JOB' kind FROM jobs ORDER BY id DESC LIMIT 100");}
  @PostMapping("/content")
  Map<String,Object> moderate(@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"ADMIN");String kind=text(b,"kind",10,true),status=text(b,"status",20,true);long id=number(b.get("id"));
    if(kind.equals("POST")){if(!Set.of("HIDDEN","REMOVED","PUBLISHED").contains(status))throw bad("Choose a valid post status.");}
    else if(kind.equals("JOB")){if(!Set.of("PUBLISHED","CLOSED","REMOVED").contains(status))throw bad("Choose a valid opportunity status.");}else throw bad("Choose a post or opportunity.");
    if(db.update("UPDATE "+(kind.equals("POST")?"posts":"jobs")+" SET status=? WHERE id=?",status,id)!=1)throw bad("Content not found.");return Map.of("message","Content status updated.");
  }
  @GetMapping("/analytics")
  List<Map<String,Object>> analytics(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"ADMIN");var result=new ArrayList<Map<String,Object>>();long id=1;
    for(String t:List.of("users","majors","skills","companies","posts","jobs","applications","invitations","messages","reports"))result.add(Map.of("id",id++,"title",t,"value",db.queryForObject("SELECT COUNT(*) FROM "+t,Long.class)));
    return result;
  }

  @GetMapping("/social/{id}")
  Map<String,Object> social(@PathVariable long id,@AuthenticationPrincipal SecurityConfig.Account a) {
    if(db.queryForObject("SELECT COUNT(*) FROM posts WHERE id=? AND status='PUBLISHED'",Integer.class,id)!=1)throw bad("Post is not available.");
    return Map.of("comments",db.queryForList("SELECT c.id,c.content,u.name FROM comments c JOIN users u ON u.id=c.user_id WHERE c.post_id=? AND c.status='VISIBLE' ORDER BY c.created_at LIMIT 100",id),"likes",db.queryForObject("SELECT COUNT(*) FROM interactions WHERE target_type='POST' AND target_id=? AND type='LIKE'",Long.class,id),"liked",db.queryForObject("SELECT COUNT(*) FROM interactions WHERE user_id=? AND target_type='POST' AND target_id=? AND type='LIKE'",Long.class,a.id,id)>0,"saved",db.queryForObject("SELECT COUNT(*) FROM interactions WHERE user_id=? AND target_type='POST' AND target_id=? AND type='SAVE'",Long.class,a.id,id)>0);
  }
  @PostMapping("/social/{id}") @Transactional
  Map<String,Object> interact(@PathVariable long id,@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"STUDENT");if(db.queryForObject("SELECT COUNT(*) FROM posts WHERE id=? AND status='PUBLISHED' FOR UPDATE",Integer.class,id)!=1)throw bad("Post is not available.");String type=text(b,"type",20,true);
    if(type.equals("COMMENT")){db.update("INSERT INTO comments(post_id,user_id,content) VALUES(?,?,?)",id,a.id,text(b,"content",2000,true));}
    else {
      if(!Set.of("LIKE","SAVE","SHARE").contains(type))throw bad("Choose like, save, share, or comment.");
      var old=db.queryForList("SELECT id FROM interactions WHERE user_id=? AND target_type='POST' AND target_id=? AND type=?",a.id,id,type);
      if(!old.isEmpty()&&!type.equals("SHARE")){for(var row:old)db.update("UPDATE interactions SET type='VIEW' WHERE id=?",row.get("id"));}
      else db.update("INSERT INTO interactions(user_id,target_type,target_id,type) VALUES(?,'POST',?,?)",a.id,id,type);
    }
    long author=db.queryForObject("SELECT author_id FROM posts WHERE id=?",Long.class,id);if(author!=a.id&&type.equals("COMMENT"))notify(author,"New project comment","POST",id);
    return Map.of("message",type.equals("COMMENT")?"Comment added.":"Updated.");
  }
  @GetMapping("/saved")
  List<Map<String,Object>> saved(@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"STUDENT");return db.queryForList("SELECT DISTINCT p.id,p.title,p.description FROM posts p JOIN interactions i ON i.target_id=p.id AND i.target_type='POST' WHERE i.user_id=? AND i.type='SAVE' AND p.status='PUBLISHED' ORDER BY p.id DESC LIMIT 100",a.id);
  }
  @GetMapping("/skills")
  List<Map<String,Object>> skills(@AuthenticationPrincipal SecurityConfig.Account a) {
    return db.queryForList("SELECT s.id,s.name,s.is_active,EXISTS(SELECT 1 FROM student_skills x WHERE x.skill_id=s.id AND x.student_id=?) selected FROM skills s ORDER BY s.name",a.id);
  }
  @PostMapping("/skills/{id}") @Transactional
  Map<String,Object> skill(@PathVariable long id,@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"STUDENT");if(db.queryForObject("SELECT COUNT(*) FROM skills WHERE id=? AND is_active=TRUE",Integer.class,id)!=1)throw bad("Choose an active skill.");
    if(Boolean.TRUE.equals(b.get("selected")))db.update("INSERT IGNORE INTO student_skills(student_id,skill_id) VALUES(?,?)",a.id,id);
    else db.update("DELETE FROM student_skills WHERE student_id=? AND skill_id=?",a.id,id);
    return Map.of("message","Skills updated.");
  }
  @GetMapping("/categories")
  List<Map<String,Object>> categories(@AuthenticationPrincipal SecurityConfig.Account a) {role(a,"ADMIN");return db.queryForList("SELECT id,name,is_active,'skills' kind FROM skills UNION ALL SELECT id,name,is_active,'majors' kind FROM majors UNION ALL SELECT id,name,is_active,'industries' kind FROM industries ORDER BY kind,name");}
  @PostMapping("/categories")
  Map<String,Object> category(@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"ADMIN");String kind=text(b,"kind",20,true);if(!Set.of("skills","majors","industries").contains(kind))throw bad("Choose a supported category.");String name=text(b,"name",100,true);
    if(b.get("id")==null)db.update("INSERT INTO "+kind+"(name) VALUES(?)",name);
    else if(db.update("UPDATE "+kind+" SET name=?,is_active=? WHERE id=?",name,Boolean.TRUE.equals(b.get("is_active")),number(b.get("id")))!=1)throw bad("Category not found.");return Map.of("message","Category saved.");
  }

  @GetMapping("/shortlist")
  List<Map<String,Object>> shortlist(@AuthenticationPrincipal SecurityConfig.Account a) {role(a,"RECRUITER");return db.queryForList("SELECT DISTINCT u.id,u.name title,u.school,u.bio FROM users u JOIN interactions i ON i.target_id=u.id AND i.target_type='STUDENT' WHERE i.user_id=? AND i.type='SAVE' AND u.status='ACTIVE' ORDER BY u.name",a.id);}
  @PostMapping("/shortlist/{id}") @Transactional
  Map<String,Object> shortlistSave(@PathVariable long id,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"RECRUITER");if(db.queryForObject("SELECT COUNT(*) FROM users WHERE id=? AND role='STUDENT' AND status='ACTIVE'",Integer.class,id)!=1)throw bad("Choose an active student.");
    if(db.queryForObject("SELECT COUNT(*) FROM interactions WHERE user_id=? AND target_type='STUDENT' AND target_id=? AND type='SAVE'",Integer.class,a.id,id)==0)db.update("INSERT INTO interactions(user_id,target_type,target_id,type) VALUES(?,'STUDENT',?,'SAVE')",a.id,id);return Map.of("message","Candidate saved to shortlist.");
  }
  @GetMapping("/recruiting")
  List<Map<String,Object>> recruiting(@AuthenticationPrincipal SecurityConfig.Account a) {role(a,"RECRUITER");return db.queryForList("SELECT j.id,j.title,CASE WHEN j.status='PUBLISHED' AND j.deadline<CURRENT_DATE THEN 'EXPIRED' ELSE j.status END status,j.deadline,(SELECT COUNT(*) FROM applications x WHERE x.job_id=j.id) applications,(SELECT COUNT(*) FROM invitations x WHERE x.job_id=j.id) invitations FROM jobs j WHERE j.company_id=? ORDER BY j.created_at DESC",company(a));}
  @GetMapping("/company-posts")
  List<Map<String,Object>> companyPosts(@AuthenticationPrincipal SecurityConfig.Account a) {role(a,"COMPANY_REP");return db.queryForList("SELECT id,title,description,status FROM posts WHERE company_id=? AND post_type='COMPANY' ORDER BY created_at DESC",company(a));}
  @PostMapping("/company-posts") @Transactional
  Map<String,Object> publishCompany(@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"COMPANY_REP");String title=text(b,"title",255,true),description=text(b,"description",5000,true),url=text(b,"url",2048,true);
    try{var mediaUri=java.net.URI.create(url);if(!("https".equals(mediaUri.getScheme())||"http".equals(mediaUri.getScheme())&&Set.of("127.0.0.1","localhost").contains(mediaUri.getHost()))||mediaUri.getHost()==null||mediaUri.getUserInfo()!=null)throw bad("Use an HTTPS media link or the local demo image.");}catch(IllegalArgumentException e){throw bad("Enter a valid media link.");}String media=text(b,"mediaType",10,true);if(!Set.of("IMAGE","VIDEO").contains(media))throw bad("Choose image or video.");
    var keys=new org.springframework.jdbc.support.GeneratedKeyHolder();long c=company(a);
    db.update(connection->{var st=connection.prepareStatement("INSERT INTO posts(author_id,company_id,post_type,title,description,status) VALUES(?,?,'COMPANY',?,?,'PUBLISHED')",java.sql.Statement.RETURN_GENERATED_KEYS);st.setLong(1,a.id);st.setLong(2,c);st.setString(3,title);st.setString(4,description);return st;},keys);
    long id=Objects.requireNonNull(keys.getKey()).longValue();db.update("INSERT INTO post_media(post_id,media_type,url) VALUES(?,?,?)",id,media,url);return Map.of("id",id,"message","Company post published.");
  }
  @GetMapping("/settings")
  List<Map<String,Object>> settings(@AuthenticationPrincipal SecurityConfig.Account a) {role(a,"ADMIN");return db.queryForList("SELECT setting_key id,setting_key title,setting_value value FROM settings WHERE setting_key IN ('community_guidelines','support_message') ORDER BY setting_key");}
  @PostMapping("/settings")
  Map<String,Object> settingsSave(@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"ADMIN");String key=text(b,"key",60,true);if(!Set.of("community_guidelines","support_message").contains(key))throw bad("Choose a supported setting.");db.update("INSERT INTO settings(setting_key,setting_value) VALUES(?,?) ON DUPLICATE KEY UPDATE setting_value=VALUES(setting_value)",key,text(b,"value",3000,true));return Map.of("message","Setting saved.");
  }

  @GetMapping("/candidates/{id}")
  Map<String,Object> candidate(@PathVariable long id,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"RECRUITER");var people=db.queryForList("SELECT id,name,school,grad_year,bio FROM users WHERE id=? AND role='STUDENT' AND status='ACTIVE'",id);
    if(people.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Student not found.");
    return Map.of("student",people.get(0),"posts",db.queryForList("SELECT p.id,p.title,p.description,p.verification_status,(SELECT pm.url FROM post_media pm WHERE pm.post_id=p.id ORDER BY pm.sort_order,pm.id LIMIT 1) media_url,(SELECT pm.media_type FROM post_media pm WHERE pm.post_id=p.id ORDER BY pm.sort_order,pm.id LIMIT 1) media_type FROM posts p WHERE p.author_id=? AND p.post_type='PORTFOLIO' AND p.status='PUBLISHED' ORDER BY p.created_at DESC",id));
  }

  @GetMapping("/discover-companies")
  List<Map<String,Object>> discoverCompanies(@RequestParam(defaultValue="") String q) {
    if(q.length()>150)throw bad("Search must be 150 characters or fewer.");
    return db.queryForList("SELECT c.id,c.name title,c.description,c.website,c.culture,c.locations,(SELECT GROUP_CONCAT(p.title SEPARATOR ', ') FROM posts p WHERE p.company_id=c.id AND p.is_showcased=TRUE AND p.verification_status='APPROVED' AND p.status='PUBLISHED') showcased_work FROM companies c WHERE c.status='ACTIVE' AND c.name LIKE ? ORDER BY c.name LIMIT 100","%"+q+"%");
  }
  @PostMapping("/portfolio/{id}/details") @Transactional
  Map<String,Object> postDetails(@PathVariable long id,@RequestBody Map<String,Object>b,@AuthenticationPrincipal SecurityConfig.Account a) {
    role(a,"STUDENT");if(db.queryForObject("SELECT COUNT(*) FROM posts WHERE id=? AND author_id=? AND status='PUBLISHED' FOR UPDATE",Integer.class,id,a.id)!=1)throw bad("Choose your own published project.");
    if(b.get("skillIds") instanceof List<?> ids){if(ids.size()>20)throw bad("Choose at most 20 skills.");for(Object v:ids){long skill=number(v);if(db.queryForObject("SELECT COUNT(*) FROM skills WHERE id=? AND is_active=TRUE",Integer.class,skill)!=1)throw bad("Choose active skills.");db.update("INSERT IGNORE INTO post_skills(post_id,skill_id) VALUES(?,?)",id,skill);}}
    String c=Objects.toString(b.get("companyId"),"").strip();
    if(!c.isEmpty()){
      long company=number(c);if(db.queryForObject("SELECT COUNT(*) FROM companies WHERE id=? AND status='ACTIVE'",Integer.class,company)!=1)throw bad("Choose an active company.");
      if(db.queryForObject("SELECT COUNT(*) FROM posts WHERE id=? AND verification_status IN ('PENDING','APPROVED')",Integer.class,id)>0)throw bad("This project already has a pending or approved collaboration.");
      db.update("UPDATE posts SET company_id=?,verification_status='PENDING',verified_by=NULL,verified_at=NULL,is_showcased=FALSE WHERE id=?",company,id);
      for(var rep:db.queryForList("SELECT id FROM users WHERE company_id=? AND role='COMPANY_REP' AND status='ACTIVE'",company))notify(((Number)rep.get("id")).longValue(),"Collaboration awaiting review","POST",id);
    }
    return Map.of("message","Project details saved. Company verification requires approval.");
  }

  @GetMapping("/majors") List<Map<String,Object>> majors(){return db.queryForList("SELECT id,name FROM majors WHERE is_active=TRUE ORDER BY name");}

  @GetMapping("/company-content/{id}")
  List<Map<String,Object>> companyContent(@PathVariable long id){
    return db.queryForList("SELECT p.id,p.title,p.description,p.verification_status,(SELECT pm.url FROM post_media pm WHERE pm.post_id=p.id ORDER BY pm.sort_order,pm.id LIMIT 1) media_url,(SELECT pm.media_type FROM post_media pm WHERE pm.post_id=p.id ORDER BY pm.sort_order,pm.id LIMIT 1) media_type FROM posts p JOIN companies c ON c.id=p.company_id WHERE c.id=? AND c.status='ACTIVE' AND p.status='PUBLISHED' AND (p.post_type='COMPANY' OR (p.verification_status='APPROVED' AND p.is_showcased=TRUE)) ORDER BY p.created_at DESC LIMIT 100",id);
  }

  @GetMapping("/industries") List<Map<String,Object>> industries(){return db.queryForList("SELECT id,name FROM industries WHERE is_active=TRUE ORDER BY name");}
}
