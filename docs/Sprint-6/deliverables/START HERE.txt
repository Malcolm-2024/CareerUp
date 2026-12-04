CAREERUP FINAL PROJECT - LOCAL PREVIEW

Extract the whole ZIP into a NEW folder. Keep Sprint 5 intact.
Open the extracted CareerUp-Final folder in IntelliJ to see the full project structure.

Windows: docs/Sprint-6/deliverables/CareerUp.exe
Mac: docs/Sprint-6/deliverables/Start CareerUp.command

Windows includes its Java and pinned MySQL runtime. Normal Start does not need a rebuild.
The first Mac setup and the first source rebuild may need internet for official runtime/build downloads.
Mac execution has not been verified on this Windows machine.

Walkthrough: docs/Sprint-6/docs/CareerUp-Final-Walkthrough.pdf
Phone-friendly reading: docs/Sprint-6/docs/Phone-Guide.html
Editable rehearsal checklist: docs/Sprint-6/docs/Use-Case-Checklist.csv
Official requirements: docs/Sprint-6/docs/Official-System-Requirements.docx

Demo password for all five accounts: CareerUp4!
student@careerup.demo | recruiter@careerup.demo | company@careerup.demo
advisor@careerup.demo | admin@careerup.demo

Database: careerup_final, usually MySQL port 3316; application usually port 8086.
The launcher chooses free ports when needed. Its actual private connection is written to:
docs/Sprint-6/deliverables/.local/IntelliJ MySQL Connection.txt
Keep the application running when connecting IntelliJ to MySQL.

Edit runnable code only inside docs/Sprint-6/deliverables.
After editing, right-click Team Tools/Rebuild CareerUp.cmd in IntelliJ:
Open In > Open in Associated Application.
Use Stop CareerUp.cmd to stop only this copy. Rebuild and Stop retain its saved local data.
Do not delete .local or copy .local into GitHub. Local databases are not shared by Git pull.

This package is a preview. NOTHING HAS BEEN PUSHED TO GITHUB.
Previous sprints and the existing Git clone have not been modified.
Only publish later when the team explicitly chooses to do so.
