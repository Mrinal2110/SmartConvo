"""folenzo Communities: publishers share documents, followers read, listen and ask about them on their own
phones, and a relevant question a publication can't answer goes privately to the publisher.

Same Cloud Run service and Firebase project as the answer helper. The app never writes to Firestore or
Storage itself: every change goes through these endpoints, which check the Firebase sign-in token and the
caller's role on every request. Feature-flagged in the app (off by default) and off on the server until
SC_COMMUNITIES=1.
"""
