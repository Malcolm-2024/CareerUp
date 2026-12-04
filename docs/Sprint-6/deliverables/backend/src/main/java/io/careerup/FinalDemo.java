package io.careerup;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
@Component @Profile("demo")
public class FinalDemo {
 private final JdbcTemplate db;
 public FinalDemo(JdbcTemplate db){this.db=db;}
 @EventListener(ApplicationReadyEvent.class) @Transactional
 public void ready(){
  if(db.queryForObject("SELECT COUNT(*) FROM settings WHERE setting_key='final_demo_v2'",Integer.class)>0)return;
  // Only first-run sample opportunities are refreshed. User-created opportunities are untouched.
  db.update("INSERT INTO jobs(company_id,posted_by,title,description,location,employment_type,deadline,status) SELECT company_id,id,'Application Support Intern','Help improve enterprise applications, document issues, and support users. Share a portfolio project that demonstrates your approach.','Tallahassee, FL','INTERNSHIP',DATE_ADD(CURRENT_DATE,INTERVAL 30 DAY),'PUBLISHED' FROM users WHERE id=9102 AND NOT EXISTS(SELECT 1 FROM jobs WHERE title='Application Support Intern' AND posted_by=9102)");
  db.update("UPDATE jobs SET deadline=DATE_ADD(CURRENT_DATE,INTERVAL 30 DAY) WHERE posted_by IN (9102) AND status='PUBLISHED'");
  db.update("INSERT IGNORE INTO settings(setting_key,setting_value) VALUES('community_guidelines','Show your own work. Give credit. Keep conversations professional.'),('support_message','Need help? Message a CareerUp administrator.'),('final_demo_v2','ready')");
 }
}
