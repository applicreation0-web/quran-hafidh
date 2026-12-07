# Haafidh offline voice transport
SDK @tilawa/core 2.1.0, upstream reference 68e87c1ab1dccea536faa596fa9675af7abb6935.
Worker follows the archived Voice Lab 0.7.1 protocol; official SDK and model are unmodified.
Build on a trusted machine: npm install; python3 prepare-assets.py; npm run build.
All model bytes must match pinned-assets.json. The build is not a qualified release.
No microphone or network is opened by the script on Android. Native integration and device qualification must be completed before enabling the UI.
