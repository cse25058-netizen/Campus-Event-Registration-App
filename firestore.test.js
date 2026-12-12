const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const STUDENT_UID = "student_alice";
const OTHER_STUDENT_UID = "student_bob";
const ORGANIZER_UID = "organizer_prof";
const ADMIN_UID = "admin_root";
const ADMIN_EMAIL = "cse25058@cemk.ac.in";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(ms = 2000) {
  return new Date(Date.now() - ms);
}

function validUserPayload(uid, overrides = {}) {
  const now = pastDate(5000);
  return {
    userId: uid,
    fullName: "Alice Johnson",
    email: "alice@campus.edu",
    studentId: "CSE2025001",
    department: "Computer Science",
    course: "B.Tech",
    semester: "6th",
    collegeName: "Campus Institute of Technology",
    phoneNumber: "9876543210",
    interests: ["Hackathon", "Technical"],
    role: "student",
    suspended: false,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validEventPayload(organizerId, overrides = {}) {
  const now = pastDate(5000);
  const start = Date.now() + 86400000;
  return {
    title: "AI Campus Hackathon 2026",
    description: "Build next-generation campus tools with Gemini and Firebase over 24 hours.",
    category: "Hackathon",
    posterKey: "tech",
    venue: "Innovation Auditorium",
    organizerName: "Tech Club",
    organizerId,
    startTimeMillis: start,
    endTimeMillis: start + 28800000,
    registrationDeadlineMillis: start - 3600000,
    capacity: 100,
    registeredCount: 0,
    checkedInCount: 0,
    status: "published",
    featured: true,
    approvalRequired: false,
    customQuestion: "What is your team name?",
    ratingSum: 0,
    ratingCount: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validRegistrationPayload(eventId, organizerId, userId, overrides = {}) {
  const now = pastDate(2000);
  return {
    registrationCode: "CC-8F4A2B",
    eventId,
    eventTitle: "AI Campus Hackathon 2026",
    eventVenue: "Innovation Auditorium",
    eventCategory: "Hackathon",
    eventStartMillis: Date.now() + 86400000,
    organizerId,
    userId,
    studentName: "Alice Johnson",
    studentEmail: "alice@campus.edu",
    studentId: "CSE2025001",
    department: "Computer Science",
    phoneNumber: "9876543210",
    customAnswer: "Team Neural",
    status: "confirmed",
    qrToken: "QR_TOKEN_VALID_123456",
    checkedIn: false,
    checkedInMillis: 0,
    feedbackRating: 0,
    feedbackComment: "",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("events").get());
  await assertFails(unauth.collection("users").doc(STUDENT_UID).get());
  await assertFails(unauth.collection("registrations").get());
  await assertFails(unauth.collection("announcements").get());
  await assertFails(unauth.collection("users").doc(STUDENT_UID).set(validUserPayload(STUDENT_UID)));
});

test("User profile isolation and privilege-escalation prevention", async () => {
  const aliceDb = testEnv.authenticatedContext(STUDENT_UID, { email: "alice@campus.edu", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(OTHER_STUDENT_UID, { email: "bob@campus.edu", email_verified: true }).firestore();

  // Cannot self-assign admin role or suspended=true
  await assertFails(aliceDb.collection("users").doc(STUDENT_UID).set(validUserPayload(STUDENT_UID, { role: "admin" })));
  await assertFails(aliceDb.collection("users").doc(STUDENT_UID).set(validUserPayload(STUDENT_UID, { suspended: true })));

  // Valid student profile creation succeeds
  await assertSucceeds(aliceDb.collection("users").doc(STUDENT_UID).set(validUserPayload(STUDENT_UID)));

  // Cannot escalate role on update or inject ghost fields
  await assertFails(aliceDb.collection("users").doc(STUDENT_UID).update({ role: "admin", updatedAt: pastDate(500) }));
  await assertFails(aliceDb.collection("users").doc(STUDENT_UID).update({ isVerified: true, updatedAt: pastDate(500) }));

  // Valid profile update succeeds
  await assertSucceeds(aliceDb.collection("users").doc(STUDENT_UID).update({ department: "AI & ML", updatedAt: pastDate(500) }));

  // Cross-user PII read/write blocked
  await assertFails(bobDb.collection("users").doc(STUDENT_UID).get());
  await assertFails(bobDb.collection("users").doc(STUDENT_UID).update({ fullName: "Hacked", updatedAt: pastDate(500) }));
});

test("Email spoofing test: unverified admin email rejected, verified admin email allowed", async () => {
  const spoofedAdminDb = testEnv.authenticatedContext("spoof_uid", { email: ADMIN_EMAIL, email_verified: false }).firestore();
  const realAdminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();

  await assertFails(spoofedAdminDb.collection("events").doc("evt_1").set(validEventPayload("spoof_uid")));
  await assertSucceeds(realAdminDb.collection("events").doc("evt_1").set(validEventPayload(ADMIN_UID)));
});

test("Organizer and Student event workflows, registration atomicity, and QR check-in", async () => {
  const now = pastDate(5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("organizers").doc(ORGANIZER_UID).set({
      userId: ORGANIZER_UID,
      name: "Prof. Organizer",
      email: "org@campus.edu",
      department: "CSE",
      active: true,
      createdAt: now,
    });
  });

  const orgDb = testEnv.authenticatedContext(ORGANIZER_UID, { email: "org@campus.edu", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(STUDENT_UID, { email: "alice@campus.edu", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(OTHER_STUDENT_UID, { email: "bob@campus.edu", email_verified: true }).firestore();

  // Student cannot create event
  await assertFails(aliceDb.collection("events").doc("evt_student").set(validEventPayload(STUDENT_UID)));

  // Organizer creates draft and published events
  await assertSucceeds(orgDb.collection("events").doc("evt_pub").set(validEventPayload(ORGANIZER_UID)));
  await assertSucceeds(orgDb.collection("events").doc("evt_draft").set(validEventPayload(ORGANIZER_UID, { status: "draft" })));

  // Student filtered query for published/completed events succeeds; unfiltered fails; draft read fails
  await assertSucceeds(aliceDb.collection("events").where("status", "in", ["published", "completed"]).get());
  await assertFails(aliceDb.collection("events").get());
  await assertFails(aliceDb.collection("events").doc("evt_draft").get());

  // Deterministic registration ID enforced
  const regId = `reg_evt_pub_${STUDENT_UID}`;
  await assertFails(aliceDb.collection("registrations").doc("wrong_reg_id").set(validRegistrationPayload("evt_pub", ORGANIZER_UID, STUDENT_UID)));
  await assertSucceeds(aliceDb.collection("registrations").doc(regId).set(validRegistrationPayload("evt_pub", ORGANIZER_UID, STUDENT_UID)));

  // Atomic seat increment by +1 succeeds; jumping capacity or modifying title as student fails
  await assertSucceeds(aliceDb.collection("events").doc("evt_pub").update({ registeredCount: 1, updatedAt: pastDate(500) }));
  await assertFails(aliceDb.collection("events").doc("evt_pub").update({ capacity: 999, updatedAt: pastDate(500) }));

  // Student cannot check themselves in
  await assertFails(aliceDb.collection("registrations").doc(regId).update({ checkedIn: true, status: "attended", updatedAt: pastDate(400) }));

  // Bob cannot view Alice's registration
  await assertFails(bobDb.collection("registrations").doc(regId).get());
  await assertFails(bobDb.collection("registrations").get());

  // Filtered student registration query succeeds
  await assertSucceeds(aliceDb.collection("registrations").where("userId", "==", STUDENT_UID).get());

  // Organizer checks Alice in & logs attendance
  await assertSucceeds(orgDb.collection("registrations").doc(regId).update({
    checkedIn: true,
    checkedInMillis: Date.now(),
    status: "attended",
    updatedAt: pastDate(300),
  }));
  await assertSucceeds(orgDb.collection("attendance").doc(`att_${regId}`).set({
    eventId: "evt_pub",
    eventTitle: "AI Campus Hackathon 2026",
    registrationId: regId,
    userId: STUDENT_UID,
    organizerId: ORGANIZER_UID,
    studentName: "Alice Johnson",
    studentId: "CSE2025001",
    checkedInBy: ORGANIZER_UID,
    checkedInAt: pastDate(200),
  }));

  // Student submits feedback and rating
  await assertSucceeds(aliceDb.collection("registrations").doc(regId).update({
    feedbackRating: 5,
    feedbackComment: "Amazing organization!",
    updatedAt: pastDate(100),
  }));
  await assertSucceeds(aliceDb.collection("events").doc("evt_pub").update({
    ratingSum: 5,
    ratingCount: 1,
    updatedAt: pastDate(100),
  }));
});

test("Bookmarks, Notifications, and Campus Announcements parity", async () => {
  const now = pastDate(2000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("organizers").doc(ORGANIZER_UID).set({
      userId: ORGANIZER_UID,
      name: "Prof. Organizer",
      email: "org@campus.edu",
      department: "CSE",
      active: true,
      createdAt: now,
    });
  });

  const orgDb = testEnv.authenticatedContext(ORGANIZER_UID, { email: "org@campus.edu", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(STUDENT_UID, { email: "alice@campus.edu", email_verified: true }).firestore();

  // Announcement creation by organizer, campus read by student
  await assertSucceeds(orgDb.collection("announcements").doc("ann_1").set({
    title: "Hackathon Venue Shift",
    message: "Moved to Main Innovation Hall B.",
    eventId: "evt_pub",
    eventTitle: "AI Campus Hackathon 2026",
    authorId: ORGANIZER_UID,
    authorName: "Prof. Organizer",
    priority: "urgent",
    visibility: "campus",
    createdAt: now,
  }));
  await assertSucceeds(aliceDb.collection("announcements").where("visibility", "==", "campus").get());
  await assertFails(aliceDb.collection("announcements").get());

  // Bookmarks scoped to userId
  await assertSucceeds(aliceDb.collection("users").doc(STUDENT_UID).collection("bookmarks").doc("evt_pub").set({
    eventId: "evt_pub",
    createdAt: now,
  }));
  await assertSucceeds(aliceDb.collection("users").doc(STUDENT_UID).collection("bookmarks").get());

  // Notifications scoped to userId
  await assertSucceeds(aliceDb.collection("notifications").doc("notif_1").set({
    userId: STUDENT_UID,
    title: "Registration Confirmed",
    message: "Your seat is confirmed.",
    type: "registration",
    eventId: "evt_pub",
    read: false,
    createdAt: now,
  }));
  await assertSucceeds(aliceDb.collection("notifications").where("userId", "==", STUDENT_UID).get());
  await assertSucceeds(aliceDb.collection("notifications").doc("notif_1").update({ read: true }));
});
