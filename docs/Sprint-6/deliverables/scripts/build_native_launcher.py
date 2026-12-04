"""Build the small Git-safe Windows bootstrap and Java launcher; preserve local runtimes/data."""
from pathlib import Path
import os,subprocess
root=Path(__file__).resolve().parents[1]
jdk=Path(os.environ['JAVA_HOME']);classes=root/'.local/launcher-classes';classes.mkdir(parents=True,exist_ok=True)
subprocess.run([str(jdk/'bin/javac.exe'),'--release','21','-d',str(classes),str(root/'launcher/src/CareerUpLauncher.java')],check=True)
subprocess.run([str(jdk/'bin/jar.exe'),'--create','--file',str(root/'launcher/careerup-launcher.jar'),'--main-class','CareerUpLauncher','-C',str(classes),'.'],check=True)
csc=Path(os.environ.get('WINDIR','C:/Windows'))/'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
subprocess.run([str(csc),'/nologo','/target:winexe','/platform:x64','/reference:System.IO.Compression.dll','/reference:System.IO.Compression.FileSystem.dll','/reference:System.Windows.Forms.dll','/out:'+str((root/'CareerUp.exe').resolve()),str((root/'launcher/src/CareerUpBootstrap.cs').resolve())],check=True)
print('Built Git-safe bootstrap. Java/MySQL are located or installed privately at first launch.')
