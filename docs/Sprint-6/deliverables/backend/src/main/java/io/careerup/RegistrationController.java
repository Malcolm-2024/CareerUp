package io.careerup;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
@RestController
public class RegistrationController {
 private final JdbcTemplate db;private final PasswordEncoder passwords;
 public RegistrationController(JdbcTemplate db,PasswordEncoder passwords){this.db=db;this.passwords=passwords;}
 @PostMapping("/api/auth/register")
 Map<String,Object> register(@RequestBody Map<String,String> b){
  String name=b.getOrDefault("name","").strip(),email=b.getOrDefault("email","").strip().toLowerCase(Locale.ROOT),password=b.getOrDefault("password",""),role=b.getOrDefault("role","");
  if(name.isEmpty()||name.length()>150)throw bad("Enter your name (150 characters or fewer).");
  if(email.length()>255||!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))throw bad("Enter a valid email address.");
  if(password.length()<10||password.length()>72||password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)throw bad("Use a password of 10–72 bytes.");
  if(!Set.of("STUDENT","RECRUITER","COMPANY_REP","CAREER_ADVISOR").contains(role))throw bad("Choose a supported account type. Administrator accounts cannot be registered.");
  if(db.queryForObject("SELECT COUNT(*) FROM users WHERE email=?",Integer.class,email)>0)throw bad("This email is already registered. Sign in instead.");
  try{db.update("INSERT INTO users(name,email,password_hash,role,status) VALUES(?,?,?,?,?)",name,email,passwords.encode(password),role,role.equals("STUDENT")?"ACTIVE":"PENDING");}catch(org.springframework.dao.DuplicateKeyException e){throw bad("This email is already registered. Sign in instead.");}
  return Map.of("message",role.equals("STUDENT")?"Account created. You can now sign in.":"Account requested. An administrator must approve it before you can sign in.");
 }
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
}
