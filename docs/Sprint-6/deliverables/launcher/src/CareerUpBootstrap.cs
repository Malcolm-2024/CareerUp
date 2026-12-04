using System;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Diagnostics;
using System.Text;
using System.Text.RegularExpressions;
using System.Security.Cryptography;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using System.Windows.Forms;

// Git-friendly Windows entry point: does not require jpackage's adjacent JVM.
// Only private .local/tools and .local/downloads are installed. No registry/PATH edits.
class CareerUpBootstrap {
 static string root, local;
 static bool check, quiet;
 static Form window;
 static Label label;
 static string Quote(string s) { return "\"" + Regex.Replace(s, @"(\\*)""", "$1$1\\\"") .TrimEnd('\\') + new string('\\',s.Reverse().TakeWhile(c=>c=='\\').Count()*2)+"\""; }
 static void Note(string s) {
  Directory.CreateDirectory(local);
  File.AppendAllText(Path.Combine(local,"bootstrap.log"),DateTime.UtcNow.ToString("o")+" "+s+Environment.NewLine);
  if(label!=null && !window.IsDisposed) window.BeginInvoke((Action)(()=>label.Text=s));
 }
 static bool Valid(string java) {
  if(!File.Exists(java)) return false;
  try {
   var p=Process.Start(new ProcessStartInfo(java,"-version"){UseShellExecute=false,CreateNoWindow=true,RedirectStandardError=true,RedirectStandardOutput=true});
   var output=p.StandardError.ReadToEnd()+p.StandardOutput.ReadToEnd();
   if(!p.WaitForExit(8000)){p.Kill();return false;}
   var m=Regex.Match(output,"version \\\"([0-9]+)");
   return p.ExitCode==0 && m.Success && Int32.Parse(m.Groups[1].Value)>=21;
  } catch { return false; }
 }
 static IEnumerable<string> Candidates() {
  yield return Path.Combine(root,"runtime","bin","java.exe");
  var tools=Path.Combine(local,"tools");
  if(Directory.Exists(tools))foreach(var d in Directory.GetDirectories(tools))yield return Path.Combine(d,"bin","java.exe");
  yield return Path.GetFullPath(Path.Combine(root,"..","..","Sprint-4","deliverables","runtime","bin","java.exe"));
  var home=Environment.GetEnvironmentVariable("JAVA_HOME");if(!String.IsNullOrEmpty(home))yield return Path.Combine(home,"bin","java.exe");
  var jdks=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),".jdks");
  if(Directory.Exists(jdks))foreach(var d in Directory.GetDirectories(jdks).OrderByDescending(x=>x))yield return Path.Combine(d,"bin","java.exe");
  foreach(var d in (Environment.GetEnvironmentVariable("PATH")??"").Split(Path.PathSeparator))if(!String.IsNullOrWhiteSpace(d))yield return Path.Combine(d.Trim('"'),"java.exe");
  foreach(var vendor in new[]{"Java","Eclipse Adoptium","Amazon Corretto","Microsoft"}){
   var dir=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),vendor);
   if(Directory.Exists(dir))foreach(var d in Directory.GetDirectories(dir))yield return Path.Combine(d,"bin","java.exe");
  }
 }
 static string DownloadJava() {
  Note("Installing private Java 21 (first run needs internet)...");
  var downloads=Path.Combine(local,"downloads");Directory.CreateDirectory(downloads);
  var zip=Path.Combine(downloads,"java21.zip");var partial=zip+".part";
  ServicePointManager.SecurityProtocol|=SecurityProtocolType.Tls12;
  using(var client=new WebClient()) {
   client.Headers[HttpRequestHeader.UserAgent]="CareerUp-Local-Launcher/1.1";
   var checksum=Regex.Match(client.DownloadString("https://corretto.aws/downloads/latest_sha256/amazon-corretto-21-x64-windows-jdk.zip"),@"\b[a-fA-F0-9]{64}\b").Value;
   if(checksum.Length!=64)throw new Exception("The official Java checksum could not be read. Nothing was installed.");
   client.DownloadFile("https://corretto.aws/downloads/latest/amazon-corretto-21-x64-windows-jdk.zip",partial);
   using(var sha=SHA256.Create())using(var stream=File.OpenRead(partial)){
    var actual=BitConverter.ToString(sha.ComputeHash(stream)).Replace("-","");
    if(!actual.Equals(checksum,StringComparison.OrdinalIgnoreCase))throw new Exception("Java checksum mismatch. Nothing was installed. Try again later.");
   }
   if(File.Exists(zip))File.Delete(zip);File.Move(partial,zip);
  }
  var stage=Path.Combine(local,"tools","java-stage-"+Guid.NewGuid().ToString("N"));Directory.CreateDirectory(stage);
  using(var archive=ZipFile.OpenRead(zip))foreach(var entry in archive.Entries){
   var dest=Path.GetFullPath(Path.Combine(stage,entry.FullName));
   if(!dest.StartsWith(stage+Path.DirectorySeparatorChar,StringComparison.OrdinalIgnoreCase))throw new Exception("Unsafe Java archive entry.");
   if(entry.FullName.EndsWith("/")){Directory.CreateDirectory(dest);continue;}
   Directory.CreateDirectory(Path.GetDirectoryName(dest));entry.ExtractToFile(dest);
  }
  var java=Directory.GetDirectories(stage).Select(d=>Path.Combine(d,"bin","java.exe")).FirstOrDefault(Valid);
  if(java==null)throw new Exception("The official Java package did not contain Java 21 or later.");
  var jdk=Directory.GetParent(Directory.GetParent(java).FullName).FullName;
  var installed=Path.Combine(local,"tools","java21-"+Guid.NewGuid().ToString("N"));Directory.Move(jdk,installed);
  return Path.Combine(installed,"bin","java.exe");
 }
 static int Run(string[] args) {
  if(!File.Exists(Path.Combine(root,"launcher","careerup-launcher.jar")))throw new Exception("Extract the complete Sprint 6 package before starting.");
  string java=Candidates().Distinct(StringComparer.OrdinalIgnoreCase).FirstOrDefault(Valid);
  if(java==null)java=DownloadJava();
  Note("Using Java: "+java);
  if(check){File.WriteAllText(Path.Combine(local,"bootstrap-runtime.txt"),java);return 0;}
  var filtered=args.Where(a=>a!="--check-runtime").ToArray();
  var arguments="-jar "+Quote(Path.Combine(root,"launcher","careerup-launcher.jar"))+" "+Quote("--root="+root)+" "+String.Join(" ",filtered.Select(Quote));
  Note("Starting CareerUp launcher. Existing local data is preserved.");
  using(var process=Process.Start(new ProcessStartInfo(java,arguments){WorkingDirectory=root,UseShellExecute=false,CreateNoWindow=true})){
   process.WaitForExit();if(process.ExitCode!=0)throw new Exception("CareerUp could not start. See .local/launcher.log and .local/bootstrap.log.");return 0;
  }
 }
 [STAThread] static int Main(string[] args) {
  root=Path.GetDirectoryName(System.Reflection.Assembly.GetExecutingAssembly().Location);local=Path.Combine(root,".local");
  check=args.Contains("--check-runtime");quiet=args.Contains("--headless")||check;
  if(quiet){try{return Run(args);}catch(Exception e){Note(e.Message);return 1;}}
  Application.EnableVisualStyles();window=new Form(){Text="CareerUp",Width=500,Height=170,StartPosition=FormStartPosition.CenterScreen,FormBorderStyle=FormBorderStyle.FixedDialog,MaximizeBox=false};
  label=new Label(){Text="Finding Java and preparing CareerUp...",AutoSize=false,Left=20,Top=25,Width=445,Height=45};
  window.Controls.Add(label);window.Controls.Add(new ProgressBar(){Left=20,Top=80,Width=445,Style=ProgressBarStyle.Marquee});
  int result=0;
  window.Shown+=async (sender,e)=>{
   try{await Task.Run(()=>Run(args));}catch(Exception error){result=1;Note(error.Message);MessageBox.Show(window,error.Message+"\n\nFirst-time setup needs internet access. No existing database was deleted.","CareerUp startup",MessageBoxButtons.OK,MessageBoxIcon.Error);}finally{window.Close();}
  };
  Application.Run(window);return result;
 }
}
