# BugDNA
Code checker for Java, Python and C. It that explains mistakes and tracks the ones you repeat.

## Run locally (needs JDK 17+, plus gcc and python3 for C and Python)
    javac -d out src/Main.java
    java -cp out Main
Open http://localhost:8080

Optional AI explanations: set `ANTHROPIC_API_KEY` (and `AI_MODEL`) before running.

## Deploy (live link)
Push to GitHub, then create a Web Service on Render.com with "Docker" runtime. It uses the Dockerfile and the PORT variable automatically.
