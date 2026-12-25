"""Made-up Community data for testing the app with a single tester (Bru, 18 Dec 2026).

    python -m tools.seed_demo apply     # create the demo communities and posts (skips any that already exist)
    python -m tools.seed_demo remove    # delete every demo item, with what people did on it (saves, reactions, ...)
    python -m tools.seed_demo status    # count what is there

Everything goes through the same code as the app (communities/api.py: handle rules, file checks, text extraction),
owned by one made-up account (DEMO_UID), and is tagged demo=true so it can be removed in one step and is skipped by
the learning loop (learning.py). Every name, place, number and organisation here is fictional.

Each signed-in tester (at most [MAX_FOLLOWERS] accounts) follows every demo community (Bru: link them all to me), so Home has
posts at once. Follows are tagged demo too and removed with the rest.
"""

import hashlib
import io
import sys
from datetime import datetime, timedelta, timezone

DEMO_UID = "demo-folenzo"
MAX_FOLLOWERS = 50

# (handle, name, kind, description, verified, follow, posts). A post is (title, kind, category, description, body).
# body: a str for a text update, or a list of lines for a one-page PDF.
COMMUNITIES = [
    ("maplewood_school", "Maplewood Public School", "school",
     "Circulars, exams and events for Maplewood Public School students and parents. (Demo community)", True, True, [
         ("Term 2 exam timetable", "file", "notice", "Exam dates for classes 6 to 10. Students report by 8:30 am.", [
             "MAPLEWOOD PUBLIC SCHOOL", "Term 2 examination timetable", "",
             "Mathematics: Monday 12 January, 9:00 am to 12:00 pm.",
             "Science: Wednesday 14 January, 9:00 am to 12:00 pm.",
             "English: Friday 16 January, 9:00 am to 11:30 am.",
             "Social studies: Tuesday 20 January, 9:00 am to 11:30 am.",
             "Students must report by 8:30 am and bring their admit card.",
             "Calculators are not allowed in the mathematics exam.",
             "Results will be shared with parents on 6 February."]),
         ("Fee notice: Term 2", "text", "notice", "Fees and the last date for students of all classes.",
          "Term 2 fees are due by 10 January. The fee for classes 1 to 5 is Rs 18,500 and for classes 6 to 10 is "
          "Rs 21,000. A late fee of Rs 500 applies after 10 January. Parents can pay at the school office or by "
          "bank transfer; write the student's name and class in the reference."),
         ("School holidays 2027", "text", "notice", "Holidays and festivals for the coming year.",
          "The school stays closed on 26 January (Republic Day), 14 March (Holi), 15 August (Independence Day) "
          "and 2 October (Gandhi Jayanti). Winter break runs from 24 December to 1 January. Summer vacation is "
          "from 1 May to 7 June."),
         ("Sports day circular", "text", "notice", "Sports day events for students and parents.",
          "Annual sports day is on Saturday 31 January on the main ground. Events start at 8:00 am: 100 m race, "
          "relay, long jump and a parents' tug of war. Students wear house colours. Parents are welcome from "
          "9:00 am. Cricket and football finals are in the afternoon."),
     ]),
    ("kestrel_heights", "Kestrel Heights Residents' Society", "society",
     "Notices and minutes for residents of Kestrel Heights, Pune. (Demo community)", True, True, [
         ("Water cut on Sunday", "text", "notice", "Water supply notice for all towers.",
          "Water supply will be off on Sunday 11 January from 10:00 am to 4:00 pm while the overhead tanks are "
          "cleaned. Please store water on Saturday night. Tower B's lift will also be serviced the same day."),
         ("Maintenance fees 2027", "file", "notice", "New monthly maintenance fees and how to pay.", [
             "KESTREL HEIGHTS RESIDENTS' SOCIETY", "Maintenance fees from 1 April 2027", "",
             "1 BHK flats: Rs 2,800 per month.",
             "2 BHK flats: Rs 3,600 per month.",
             "3 BHK flats: Rs 4,500 per month.",
             "Fees are due by the 10th of each month.",
             "A late charge of 2% per month applies after the due date.",
             "Parking for a second car costs Rs 600 per month.",
             "Pay by bank transfer or cheque at the society office, 10 am to 1 pm."]),
         ("Minutes of the annual general meeting", "file", "notes", "Decisions from the meeting on 14 December.", [
             "KESTREL HEIGHTS RESIDENTS' SOCIETY", "Minutes of the annual general meeting, 14 December", "",
             "Present: 86 members. The meeting started at 6:00 pm.",
             "1. The accounts for last year were approved.",
             "2. Solar panels will be fitted on Tower A and Tower C by March.",
             "3. The security contract is renewed for two years.",
             "4. Rainwater harvesting repairs will be done before the monsoon.",
             "5. The next general meeting will be held in June.",
             "The meeting closed at 8:15 pm."]),
         ("Society bank account change", "file", "notice", "Our banking details changed. Please update your transfers.", [
             "KESTREL HEIGHTS RESIDENTS' SOCIETY", "Notice: change of society bank account", "",
             "From 1 February the society's account moves to Sahyadri Cooperative Bank (a demo name).",
             "Account name: Kestrel Heights Residents Society.",
             "Account number: 000123456789 (demo).",
             "IFSC: DEMO0000123 (demo).",
             "Transfers to the old account will be accepted until 31 January.",
             "Always write your flat number in the payment reference."]),
     ]),
    ("brightpath_coaching", "Brightpath Coaching Centre", "coaching",
     "Batches, tests and results for Brightpath students. (Demo community)", False, True, [
         ("New batch timings", "text", "notice", "Morning and evening batches for exams preparation.",
          "From 5 January the morning batch for class 12 students runs 6:30 am to 8:30 am and the evening batch "
          "5:00 pm to 7:00 pm. Saturday tests move to 10:00 am. Students who miss a test can sit it on Sunday."),
         ("Scholarship test details", "file", "form", "Who can apply for scholarships and how the test works.", [
             "BRIGHTPATH COACHING CENTRE", "Scholarship test 2027", "",
             "The test is on Sunday 18 January at 10:00 am.",
             "Students of class 10 and class 12 can apply.",
             "The test has 60 questions in 90 minutes: maths, physics and reasoning.",
             "The top 20 students get a 50% fee waiver for one year.",
             "The next 30 students get a 25% fee waiver.",
             "Register at the front desk by 15 January. There is no registration fee."]),
         ("Mock test results", "text", "notice", "Results of the December mock test for students.",
          "Results of the December mock test are up on the notice board. The class average was 64 out of 100. "
          "Students below 40 must attend the doubt-clearing sessions on Wednesday and Friday at 4:00 pm."),
     ]),
    ("old_mill_library", "Old Mill Lane Library", "books",
     "Rules, new books and events at the Old Mill Lane Library. (Demo community)", False, True, [
         ("Library rules", "file", "notice", "Borrowing limits, fines and opening hours of the library.", [
             "OLD MILL LANE LIBRARY", "Library rules", "",
             "Members can borrow up to 4 books at a time.",
             "Books are lent for 14 days and can be renewed once.",
             "The fine for a late book is Rs 5 per day.",
             "Reference books and newspapers cannot be taken home.",
             "The library is open 9:00 am to 8:00 pm, Tuesday to Sunday.",
             "The library is closed on Mondays and public holidays."]),
         ("New books this month", "text", "notes", "New arrivals in the library: science, history and children's books.",
          "New this month: twelve science books for students, a history of the old mill district, five maths "
          "workbooks, and a children's shelf of picture books. Ask at the desk to reserve one."),
         ("Reading week events", "text", "notice", "Free events for children and seniors during reading week.",
          "Reading week runs 19 to 25 January. Story hour for children is at 4:00 pm daily. A book club for "
          "seniors meets on Thursday at 11:00 am. Entry to all events is free."),
     ]),
]


# More communities, and many short notices across Home's keywords, so the deck and every common keyword chip have
# several posts (Bru: "I want to see filled up home with keywords"). (handle, name, kind, description, verified).
MORE_COMMUNITIES = [
    ("greenfield_farmers", "Greenfield Farmers' Group", "other", "Seeds, weather and markets for member farmers. (Demo community)", True),
    ("sunrise_clinic", "Sunrise Health Clinic", "other", "Health camps, vaccines and clinic hours. (Demo community)", False),
    ("metro_jobs", "Metro Jobs Board", "other", "Jobs, internships and training for young people. (Demo community)", False),
    ("riverbend_council", "Riverbend Town Council", "other", "Roads, water, transport and town notices. (Demo community)", True),
]

# (community handle, title, text). Each mentions one or more of Home's keywords in plain words.
NOTICES = [
    ("maplewood_school", "Admissions open for 2027", "Admissions for nursery to class 9 are open until 31 January. Parents can collect forms from the office. Students sit a short maths and English test."),
    ("maplewood_school", "Science fair for students", "The science fair is on 7 February. Students in teams of three show one project. Teachers judge on 8 February and results come out on 10 February."),
    ("maplewood_school", "Parents and teachers meeting", "Parents meet class teachers on Saturday 17 January, 9 am to 12 noon, to talk about exams and progress."),
    ("maplewood_school", "Music and arts week", "Music and arts week starts 2 February: choir, painting and a drama show for children of all classes."),
    ("maplewood_school", "Coding club starts", "A coding club for students of classes 6 to 9 meets on Wednesdays at 3:30 pm. Bring a notebook; laptops are provided."),
    ("maplewood_school", "Yoga for students", "Morning yoga for students runs on Tuesdays and Thursdays at 7:30 am in the hall, led by two PE teachers."),
    ("kestrel_heights", "Lift maintenance schedule", "Lifts in all towers are serviced on the first Monday of each month, 10 am to 1 pm. Seniors can ask security for help with bags."),
    ("kestrel_heights", "Festival lights on the campus", "Festival lights go up on 20 January. Residents can join the festivals committee; the meeting is on Friday at 7 pm in the clubhouse."),
    ("kestrel_heights", "Housing repairs this month", "Housing repairs this month: terrace waterproofing on Tower C and new railings on the stairs of Tower A."),
    ("kestrel_heights", "Safety drill on Saturday", "A fire safety drill is on Saturday at 11 am. The alarm will ring for two minutes. Please walk down the stairs, not the lifts."),
    ("kestrel_heights", "Insurance for the building", "The society renewed the building insurance for one year. The policy covers fire, flood and lift accidents. A copy is at the office."),
    ("kestrel_heights", "Solar energy update", "Solar panels on Tower A now give energy for the common lights. The society expects to save about Rs 9,000 per month."),
    ("brightpath_coaching", "Physics doubt sessions", "Physics doubt sessions for class 12 students run every Wednesday at 4 pm. Bring your questions from the last test."),
    ("brightpath_coaching", "Maths crash course for exams", "A 3-week maths crash course for board exams starts 12 January. Fee Rs 3,500. Seats are limited to 40 students."),
    ("brightpath_coaching", "Scholarships for girls", "Two full scholarships for women students in engineering preparation. Apply with your class 10 marks by 20 January."),
    ("brightpath_coaching", "Careers talk: engineering and medicine", "A free careers talk on engineering and medicine is on Sunday at 11 am. Parents are welcome."),
    ("old_mill_library", "History talk at the library", "A history talk on the old mill and the town's past is on Saturday at 5 pm. Free entry for members."),
    ("old_mill_library", "Books for children", "A new shelf of books for children aged 5 to 10 is open, with picture books, stories and simple maths puzzles."),
    ("old_mill_library", "Research room booking", "Students and researchers can book the quiet research room for 2 hours a day. Ask at the desk."),
    ("old_mill_library", "Newspapers and news archive", "The news archive now has local newspapers from the last 20 years. Ask staff to find a date for you."),
    ("greenfield_farmers", "Seeds distribution on Friday", "Certified seeds for rice and millets are given out on Friday 9 January, 8 am to 12 noon, at the panchayat hall. Bring your member card."),
    ("greenfield_farmers", "Weather alert: cold wave", "The weather office expects a cold wave from 12 to 15 January. Cover nursery beds and water fields in the evening."),
    ("greenfield_farmers", "Market prices this week", "Market prices this week: rice Rs 2,150 per quintal, millets Rs 2,900, onions Rs 1,400. Prices are from the town market."),
    ("greenfield_farmers", "Drip irrigation subsidy", "Members can apply for a 50% subsidy on drip irrigation. Forms are at the office until 31 January."),
    ("greenfield_farmers", "Organic farming training", "A two-day organic farming training is on 24 and 25 January: compost, natural pest control and selling at markets."),
    ("greenfield_farmers", "Dairy cooperative meeting", "The dairy cooperative meets on Sunday at 10 am to discuss milk prices and the new cooling centre."),
    ("greenfield_farmers", "Monsoon planning workshop", "A workshop on planning for the monsoon, water storage and crop choice is on 1 February."),
    ("sunrise_clinic", "Free health camp", "A free health camp on Sunday 11 January checks blood pressure, sugar and eyes. Seniors and children are welcome."),
    ("sunrise_clinic", "Vaccines for children", "Vaccines for children under 5 are given on Tuesdays and Fridays, 9 am to 1 pm. Bring the vaccination card."),
    ("sunrise_clinic", "Mental health helpdesk", "A mental health helpdesk is open on Thursdays from 2 pm to 5 pm. Talks are private and free."),
    ("sunrise_clinic", "Nutrition tips for winter", "Nutrition tips for winter: eat seasonal fruit, millets and greens, and drink warm water. A dietician visits on Saturdays."),
    ("sunrise_clinic", "Fitness classes for seniors", "Gentle fitness classes for seniors run on Monday and Wednesday at 8 am in the clinic garden."),
    ("metro_jobs", "Internships for students", "Ten paid internships in banking and media for college students. Apply by 25 January with a one-page CV."),
    ("metro_jobs", "Jobs fair on Saturday", "A jobs fair on Saturday 17 January with 30 employers: sales, engineering, startups and business roles."),
    ("metro_jobs", "Training: spoken English", "Free spoken English training for job seekers, 6 weeks, evenings at 6 pm. Register at the help desk."),
    ("metro_jobs", "Startups hiring now", "Five local startups are hiring for tech, design and customer support. Salaries from Rs 18,000 per month."),
    ("metro_jobs", "Volunteering with the town library", "Volunteering roles at the town library: weekend reading help for children. Certificates are given after 20 hours."),
    ("riverbend_council", "Road repairs on Station Road", "Road repairs on Station Road from 13 to 20 January. Buses use Market Street. Expect delays in the evening."),
    ("riverbend_council", "Water supply timings", "Water supply in Wards 3 and 4 is now 6 am to 9 am and 6 pm to 8 pm. Report leaks to the council office."),
    ("riverbend_council", "New bus transport route", "A new bus route 14 links the railway station, the hospital and the market every 20 minutes from 6 am to 10 pm."),
    ("riverbend_council", "Property tax due date", "Property tax for this year is due by 31 March. Pay at the council office or online and keep the receipt."),
    ("riverbend_council", "Town budget meeting", "The town budget meeting is open to the public on 22 January at 5 pm. The draft budget is on the notice board."),
    ("riverbend_council", "Cricket and football ground booking", "The town ground can be booked for cricket and football on weekends. Booking costs Rs 300 for two hours."),
    ("riverbend_council", "Climate and environment drive", "Join the climate and environment drive on Sunday: tree planting along the river and a clean-up of the bus stand."),
    ("riverbend_council", "Permits for street food stalls", "Street food stalls need a permit from 1 February. Forms are free at the council office."),
    ("riverbend_council", "Courts and law help desk", "A free law help desk with a volunteer lawyer meets on Saturdays at 11 am for questions about courts and documents."),
    ("riverbend_council", "Pensions for seniors", "Seniors can update pensions paperwork at the council office on Mondays. Bring your ID and bank passbook."),
]


def make_pdf(lines: list[str]) -> bytes:
    """A one-page A4 PDF with real text (so the cloud and the phone can read it)."""
    from reportlab.lib.pagesizes import A4
    from reportlab.pdfgen import canvas
    buf = io.BytesIO()
    c = canvas.Canvas(buf, pagesize=A4, invariant=1)
    c.setTitle(lines[1] if len(lines) > 1 else lines[0])
    y = A4[1] - 72
    for i, line in enumerate(lines):
        c.setFont("Helvetica-Bold" if i < 2 else "Helvetica", 15 if i == 0 else 12)
        c.drawString(56, y, line)
        y -= 22 if i < 2 else 18
    c.showPage()
    c.save()
    return buf.getvalue()


def _caller():
    from smartcloud.communities.api import Caller
    # Moderator: may use names close to verified ones; official: no daily limits. Its own made-up uid.
    return Caller(DEMO_UID, anonymous=False, moderator=True, official=True)


def _testers(limit: int = MAX_FOLLOWERS) -> list[str]:
    """Signed-in accounts that should follow the demo communities: real Firebase users (the app's testers), the most
    recently signed-in first (that is the tester on the phone now)."""
    from firebase_admin import auth
    from smartcloud.communities import backend
    users = [u for u in auth.list_users(app=backend.get().app).iterate_all() if u.uid != DEMO_UID and not u.disabled]
    users.sort(key=lambda u: -((u.user_metadata.last_sign_in_timestamp or 0) if u.user_metadata else 0))
    return [u.uid for u in users[:limit]]


def apply(be=None, testers: list[str] | None = None, seconds: float | None = None) -> dict:
    from smartcloud.communities import backend
    from smartcloud.communities.api import (CommunityIn, PublicationIn, create_community, create_publication,
                                            follow, publish)
    be = be or backend.get()
    db = be.db
    c = _caller()
    made = {"communities": 0, "publications": 0, "follows": 0, "skipped": 0, "done": True}
    out_of_time = _clock(seconds)
    follow_ids = []
    made_now: dict[str, tuple[str, bool]] = {}  # handle -> (community id, verified), only those created in this run
    base = datetime.now(timezone.utc)
    for ci, (handle, name, kind, desc, verified, should_follow, posts) in enumerate(COMMUNITIES):
        if out_of_time():
            made["done"] = False
            return made
        h = db.collection("handles").document(handle).get()
        if h.exists:
            cid = h.to_dict()["community_id"]
            made["skipped"] += 1
        else:
            cid = create_community(CommunityIn(handle=handle, name=name, description=desc, kind=kind), c)["community"]["id"]
            db.collection("communities").document(cid).update({"demo": True, "verified": verified})
            db.collection("handles").document(handle).update({"demo": True})
            made["communities"] += 1
            made_now[handle] = (cid, verified)
            for pi, (title, pkind, cat, pdesc, body) in enumerate(posts):
                if pkind == "text":
                    pin = PublicationIn(title=title, kind="text", text=body, category=cat, description=pdesc,
                                        rights_confirmed=True, notify=False, allow_saving=True)
                    data = None
                else:
                    data = make_pdf(body)
                    pin = PublicationIn(title=title, kind="file", mime="application/pdf", size=len(data),
                                        sha256=hashlib.sha256(data).hexdigest(), category=cat, description=pdesc,
                                        pages=1, rights_confirmed=True, notify=False, allow_saving=True)
                pid = create_publication(cid, pin, c)["publication"]["id"]
                pref = db.collection("publications").document(pid)
                if data is not None:
                    be.write_blob(pref.get().to_dict()["storage_path"], data, "application/pdf")
                publish(pid, c)
                # Spread the posts over the last few days so Home shows an order, newest first.
                when = base - timedelta(hours=6 * (ci * 4 + pi) + 1)
                pref.update({"demo": True, "published_at": when, "verified": verified})
                made["publications"] += 1
        if should_follow:
            follow_ids.append(cid)
    # The extra communities and the short notices (skipped where the community already exists).
    handles = {h: None for h in [c[0] for c in COMMUNITIES]}
    for handle, name, kind, desc, verified in MORE_COMMUNITIES:
        if out_of_time():
            made["done"] = False
            return made
        h = db.collection("handles").document(handle).get()
        if h.exists:
            made["skipped"] += 1
            handles[handle] = None
            follow_ids.append(h.to_dict()["community_id"])
            continue
        cid = create_community(CommunityIn(handle=handle, name=name, description=desc, kind=kind), c)["community"]["id"]
        db.collection("communities").document(cid).update({"demo": True, "verified": verified})
        db.collection("handles").document(handle).update({"demo": True})
        made["communities"] += 1
        handles[handle] = (cid, verified)
        follow_ids.append(cid)
    # Notices go only into communities made in this run, so a second run adds nothing twice.
    fresh = {h: v for h, v in handles.items() if v is not None}
    for i, (handle, title, text) in enumerate(NOTICES):
        target = fresh.get(handle) or made_now.get(handle) or _empty_demo_community(db, handle)
        if target is None:
            continue
        cid, verified = target
        pin = PublicationIn(title=title, kind="text", text=text, category="notice", description=text[:140],
                            rights_confirmed=True, notify=False, allow_saving=True)
        pid = create_publication(cid, pin, c)["publication"]["id"]
        publish(pid, c)
        db.collection("publications").document(pid).update(
            {"demo": True, "published_at": base - timedelta(minutes=50 * i + 20), "verified": verified})
        made["publications"] += 1
    from smartcloud.communities.api import Caller
    for uid in (testers if testers is not None else _testers()):
        for cid in follow_ids:
            follow(cid, None, Caller(uid, anonymous=False, moderator=False))
            db.collection("follows").document(f"{uid}_{cid}").update({"demo": True})
            made["follows"] += 1
    return made


# ---------------------------------------------------------------- crowd (Bru: 50+ follows, 200-300 posts, likes)

PLACES = ["Hillcrest", "Cedar Grove", "Lotus Park", "Silver Oak", "Elm Street", "Copper Hill", "Bluewater", "Pinecrest",
          "Harbour View", "Saffron Lane", "Banyan Court", "Amber Fields", "Willow Bend", "Coral Bay", "Granite Ridge",
          "Jasmine Nagar", "Tamarind Road", "Peacock Hills", "Neem Square", "Mango Grove", "Sandstone", "Lakeside",
          "Orchid Valley", "Falcon Ridge", "Monsoon Point"]
TYPES = [  # (name suffix, kind, handle suffix, post templates (title, text)); {p} = place
    ("High School", "school", "school", [
        ("{p} exam results", "Class 10 and 12 results are on the notice board. Students who scored above 90 get a merit certificate. Parents can meet teachers on Saturday."),
        ("Admissions and scholarships at {p}", "Admissions for the new year open on 1 February. Two scholarships cover full fees for students from low-income families."),
        ("{p} sports and yoga week", "Sports week: cricket, football and yoga sessions for all students from 2 to 7 February."),
        ("Maths olympiad practice", "Maths olympiad practice for students runs on Fridays at 3 pm in room 12. Teachers share past papers."),
        ("Science lab safety rules", "Students must wear goggles in the science lab. Chemicals stay in the cupboard unless a teacher is present."),
    ]),
    ("Residents' Welfare Association", "society", "rwa", [
        ("{p} water tank cleaning", "Water tanks will be cleaned on Saturday. Water supply stops from 9 am to 2 pm. Please store water the night before."),
        ("Maintenance and housing dues", "Maintenance dues for the quarter are Rs 9,600. Pay by the 10th by bank transfer. Housing repairs fund is now Rs 4.2 lakh."),
        ("{p} safety and security update", "New CCTV cameras at both gates. Visitors must sign in. Safety drill on Sunday at 10 am."),
        ("Festival celebration in {p}", "Join the festivals evening on the lawn on Saturday at 6 pm: music, food stalls and games for children."),
        ("Parking rules from next month", "Each flat gets one parking slot. A second car costs Rs 500 per month. Visitor parking is near Gate 2."),
    ]),
    ("Coaching Academy", "coaching", "academy", [
        ("{p} batch for competitive exams", "A new evening batch for competitive exams starts Monday. Physics, chemistry and maths, 6 to 8 pm."),
        ("Weekly test results", "Weekly test results are out. The topper scored 96. Students below 50 should attend Saturday revision."),
        ("Scholarships test at {p}", "Our scholarships test is on Sunday. The top 10 students get 50% off fees for a year."),
        ("Careers counselling for students", "Free careers counselling for students and parents on Saturday, about engineering, medicine and research."),
        ("Coding and AI workshop", "A two-day coding and AI workshop for class 11 students: Python basics and simple projects."),
    ]),
    ("Public Library", "books", "library", [
        ("New books at {p} library", "New books this week: history, science and children's stories. Members can reserve at the desk."),
        ("{p} library opening hours", "The library is open 9 am to 8 pm from Tuesday to Sunday and closed on Mondays and public holidays."),
        ("Book club for seniors", "The book club for seniors meets on Thursdays at 11 am. This month: a history of the old railways."),
        ("Story hour for children", "Story hour for children every day at 4 pm. Parents are welcome to stay."),
        ("Late fee and renewal rules", "Books are lent for 14 days. The late fee is Rs 5 per day. You can renew a book once online."),
    ]),
    ("Farmers' Producer Company", "other", "farmers", [
        ("{p} market prices", "Market prices this week: rice Rs 2,200 per quintal, millets Rs 2,950, onions Rs 1,350, mangoes Rs 60 a kg."),
        ("Seeds and fertiliser stock", "Seeds for rice and millets and organic fertiliser are in stock at the {p} store. Members get 10% off."),
        ("Weather and irrigation advice", "Light rain is expected this week. Pause irrigation for two days and check drains in the fields."),
        ("Dairy and fisheries meeting", "Members in dairy and fisheries meet on Sunday to plan the cooling centre and pond loans."),
        ("Organic certification camp", "An organic certification camp in {p} on 26 January helps members register their farms."),
    ]),
    ("Community Health Centre", "other", "health", [
        ("{p} vaccines schedule", "Vaccines for children are given on Tuesdays and Fridays, 9 am to 1 pm. Bring the vaccination card."),
        ("Free eye camp", "A free eye camp for seniors on Sunday. Glasses are given at half price to those who need them."),
        ("Mental health and fitness talk", "A talk on mental health and fitness for women and students on Saturday at 5 pm."),
        ("Nutrition for children", "Nutrition advice for parents: millets, pulses and seasonal fruit help children grow. Free check-ups on Wednesday."),
        ("Clinic timings change", "From Monday the clinic opens at 8 am and closes at 7 pm. Medicine counter closes at 6:30 pm."),
    ]),
    ("Employment Exchange", "other", "jobs", [
        ("{p} jobs this week", "Jobs this week: 12 sales roles, 6 engineering roles and 4 office assistants. Apply with your CV at the desk."),
        ("Internships in banking and media", "Paid internships in banking and media for graduates. Six months, Rs 15,000 per month."),
        ("Training for careers in tech", "A free training course for careers in tech: computer basics, spreadsheets and coding, 8 weeks."),
        ("Startups hiring in {p}", "Local startups are hiring in design, support and business development. Walk-in interviews on Friday."),
        ("Volunteering opportunities", "Volunteering at the town library and the health centre. Certificates after 20 hours."),
    ]),
    ("Municipal Ward Office", "other", "ward", [
        ("{p} road repairs", "Road repairs on Main Road from Monday for two weeks. Buses take the bypass. Expect delays in the morning."),
        ("Property tax and permits", "Property tax is due by 31 March. Permits for shops and street food stalls are issued on Wednesdays."),
        ("Bus transport changes", "Bus route 7 now stops at the hospital and the railway station every 15 minutes from 6 am."),
        ("Budget meeting for {p}", "The ward budget meeting is open to all residents on Friday at 5 pm. The draft budget is online."),
        ("Climate and environment drive", "Tree planting and a lake clean-up on Sunday morning as part of the climate and environment drive."),
    ]),
]
CROWD_READERS = 60   # made-up follower accounts on the tester's own demo community


def crowd_plan(n_communities: int = 50) -> list[dict]:
    """[n_communities] made-up communities from PLACES x TYPES, each with its 5 posts (250 posts for 50)."""
    import random
    rnd = random.Random(7)
    out = []
    for i in range(n_communities):
        place = PLACES[i % len(PLACES)]
        suffix, kind, hsuf, posts = TYPES[(i * 3 + i // len(PLACES)) % len(TYPES)]
        handle = (place.lower().replace(" ", "_") + "_" + hsuf)[:30]
        out.append({"handle": handle, "name": f"{place} {suffix}", "kind": kind, "verified": rnd.random() < 0.3,
                    "description": f"Notices and updates from {place} {suffix}. (Demo community)",
                    "posts": [(t.format(p=place), x.format(p=place)) for t, x in posts]})
    return out


def keywords_for(title: str, description: str, text: str) -> list[str]:
    """Keyword-search words for a post. The cloud's own rules.post_keywords when it has one (0.9.6), else plain words."""
    try:
        from smartcloud.communities.rules import post_keywords
        return post_keywords(title, description, [{"text": text}])
    except ImportError:
        import re
        return sorted({w for w in re.findall(r"[a-z]{3,}", (title + " " + description + " " + text).lower())})[:120]


def crowd(be=None, tester: str | None = None, seconds: float | None = None) -> dict:
    """The crowd on top of the first seed: 50 communities with 250 posts (likes and saves on each), followed by
    every tester; and one demo community owned by [tester] (the most recently signed-in account) with 60 made-up
    followers, so the profile shows followers too. Skips anything that already exists."""
    import random
    from smartcloud.communities import backend
    from smartcloud.communities.api import (Caller, CommunityIn, PublicationIn, create_community, create_publication,
                                            follow, publish)
    be = be or backend.get()
    db = be.db
    c = _caller()
    rnd = random.Random(11)
    base = datetime.now(timezone.utc)
    made = {"communities": 0, "publications": 0, "follows": 0, "skipped": 0, "done": True}
    out_of_time = _clock(seconds)
    ids = []
    k = 0
    for com in crowd_plan():
        if out_of_time():
            made["done"] = False
            return made
        h = db.collection("handles").document(com["handle"]).get()
        if h.exists:
            made["skipped"] += 1
            ids.append(h.to_dict()["community_id"])
            continue
        cid = create_community(CommunityIn(handle=com["handle"], name=com["name"], description=com["description"],
                                           kind=com["kind"]), c)["community"]["id"]
        db.collection("communities").document(cid).update({"demo": True, "verified": com["verified"]})
        db.collection("handles").document(com["handle"]).update({"demo": True})
        made["communities"] += 1
        ids.append(cid)
        for title, text in com["posts"]:
            pin = PublicationIn(title=title, kind="text", text=text, category="notice", description=text[:160],
                                rights_confirmed=True, notify=False, allow_saving=True)
            pid = create_publication(cid, pin, c)["publication"]["id"]
            publish(pid, c)
            k += 1
            db.collection("publications").document(pid).update({
                "demo": True, "verified": com["verified"],
                "published_at": base - timedelta(minutes=37 * k + rnd.randint(0, 30)),
                "saves": rnd.randint(0, 40), "discussions": rnd.randint(0, 12),
                "reactions": {"loved": rnd.randint(0, 180)},
                "keywords": keywords_for(title, text[:160], text)})
            made["publications"] += 1
    testers = [tester] if tester else _testers()
    for uid in testers:
        for cid in ids:
            if not db.collection("follows").document(f"{uid}_{cid}").get().exists:
                follow(cid, None, Caller(uid, anonymous=False, moderator=False))
                db.collection("follows").document(f"{uid}_{cid}").update({"demo": True})
                made["follows"] += 1
    # The tester's own demo community, with made-up followers (handles can't be reused, so one per tester).
    for uid in testers[:1]:
        handle = ("my_demo_" + hashlib.sha256(uid.encode()).hexdigest()[:8])
        if db.collection("handles").document(handle).get().exists:
            continue
        mine = Caller(uid, anonymous=False, moderator=True, official=True)
        cid = create_community(CommunityIn(handle=handle, name="My demo notes", kind="other",
                                           description="Your own demo community, with made-up followers. (Demo community)"), mine)["community"]["id"]
        db.collection("communities").document(cid).update({"demo": True})
        db.collection("handles").document(handle).update({"demo": True})
        made["communities"] += 1
        for r in range(CROWD_READERS):
            follow(cid, None, Caller(f"demo-reader-{r:02d}", anonymous=False, moderator=False))
            db.collection("follows").document(f"demo-reader-{r:02d}_{cid}").update({"demo": True})
            made["follows"] += 1
    return made


def backfill_keywords(be=None) -> int:
    """Gives every demo post a keyword list (for the cloud's keyword search)."""
    from smartcloud.communities import backend
    db = (be or backend.get()).db
    n = 0
    for pid in _demo_ids(db, "publications"):
        ref = db.collection("publications").document(pid)
        p = ref.get().to_dict() or {}
        ref.update({"keywords": keywords_for(p.get("title", ""), p.get("description", ""), p.get("text", ""))})
        n += 1
    return n


def _clock(seconds: float | None):
    """A check that says when a time budget is spent (None = no limit), so the Console can run big jobs in steps."""
    import time
    end = None if seconds is None else time.monotonic() + seconds
    return lambda: end is not None and time.monotonic() > end


def _empty_demo_community(db, handle: str):
    """(id, verified) of a demo community made earlier that still has no posts (a step stopped right after it)."""
    h = db.collection("handles").document(handle).get()
    if not h.exists:
        return None
    cid = h.to_dict()["community_id"]
    d = db.collection("communities").document(cid).get().to_dict() or {}
    if not d.get("demo") or d.get("publications", 0):
        return None
    return cid, bool(d.get("verified"))


def link(username: str, be=None) -> dict:
    """Ties the demo data to one account, found by its @username: it follows every demo community, and it owns
    "My demo notes" (the demo community with 60 made-up followers), so its profile shows them."""
    from smartcloud.communities import backend
    from smartcloud.communities.api import Caller, follow
    from firebase_admin import firestore
    be = be or backend.get()
    db = be.db
    name = username.strip().lstrip("@").lower()
    hits = [snap.id for snap in db.collection("users").where(filter=firestore.FieldFilter("username", "==", name)).limit(2).stream()]
    if len(hits) != 1:
        return {"linked": False, "found": len(hits)}
    uid = hits[0]
    made = {"linked": True, "follows": 0, "notes_moved": 0}
    for cid in _demo_ids(db, "communities"):
        d = db.collection("communities").document(cid).get().to_dict() or {}
        if d.get("name") == "My demo notes" and d.get("owner_uid") != uid:
            db.collection("communities").document(cid).update({"owner_uid": uid})
            made["notes_moved"] += 1
            continue
        if d.get("owner_uid") == uid:
            continue
        if not db.collection("follows").document(f"{uid}_{cid}").get().exists:
            follow(cid, None, Caller(uid, anonymous=False, moderator=False))
            db.collection("follows").document(f"{uid}_{cid}").update({"demo": True})
            made["follows"] += 1
    return made


FIRST = ["Aarav", "Diya", "Kabir", "Meera", "Rohan", "Anaya", "Vihaan", "Isha", "Arjun", "Saanvi", "Dev", "Tara",
         "Neel", "Kavya", "Yash", "Riya", "Ishan", "Nisha", "Kiran", "Leela", "Omar", "Zoya", "Sam", "Priya", "Jay",
         "Asha", "Ravi", "Maya", "Nikhil", "Sara"]
LAST = ["Rao", "Iyer", "Shah", "Nair", "Das"]
DEMO_PEOPLE = 60     # made-up people: all follow the tester, the tester follows 40 back (friends), each owns a demo community


def _person_names() -> list[tuple[str, str]]:
    out = []
    for i in range(DEMO_PEOPLE):
        first, last = FIRST[i % len(FIRST)], LAST[(i // len(FIRST) + i) % len(LAST)]
        out.append((f"{first} {last}", f"{first.lower()}_{last.lower()}_demo"[:31]))
    return out


def people(username: str, be=None) -> dict:
    """Made-up people for the friends pages: 60 people (users + usernames, tagged demo), each owning one demo
    community, all following [username]; [username] follows 40 of them back (friends); a few follow each other."""
    from smartcloud.communities import backend
    from smartcloud.communities.people import _set
    from firebase_admin import firestore
    be = be or backend.get()
    db = be.db
    name = username.strip().lstrip("@").lower()
    hits = [snap.id for snap in db.collection("users").where(filter=firestore.FieldFilter("username", "==", name)).limit(2).stream()]
    if len(hits) != 1:
        return {"people": False, "found": len(hits)}
    me = hits[0]
    owned = sorted(cid for cid in _demo_ids(db, "communities")
                   if (db.collection("communities").document(cid).get().to_dict() or {}).get("owner_uid") == DEMO_UID)
    made = {"people": 0, "edges": 0, "communities_owned": 0}
    uids = []
    for i, (full, uname) in enumerate(_person_names()):
        uid = f"demo-person-{i:02d}"
        held = db.collection("handles").document(uname).get()
        if held.exists and held.to_dict().get("user_uid") != uid:
            continue  # a real account has this username: leave it alone
        if not db.collection("users").document(uid).get().exists:
            made["people"] += 1
        db.collection("users").document(uid).set({"name": full, "username": uname, "demo": True,
                                                  "bio": "Made-up person for testing folenzo.", "created_at": _now()}, merge=True)
        db.collection("handles").document(uname).set({"user_uid": uid, "demo": True, "created_at": _now()})
        if i < len(owned):
            db.collection("communities").document(owned[i]).update({"owner_uid": uid})
            made["communities_owned"] += 1
        uids.append(uid)

    def edge(a, b):
        if _set(db, a, b, True):
            made["edges"] += 1
        db.collection("people_follows").document(f"{a}_{b}").update({"demo": True})

    for i, uid in enumerate(uids):
        edge(uid, me)
        if i < 40:
            edge(me, uid)
        if i + 1 < len(uids) and i % 3 == 0:
            edge(uid, uids[i + 1])
    return made


def _now():
    from datetime import datetime, timezone
    return datetime.now(timezone.utc)


def _demo_ids(db, coll: str) -> list[str]:
    from firebase_admin import firestore
    return [s.id for s in db.collection(coll).where(filter=firestore.FieldFilter("demo", "==", True)).stream()]


def remove(be=None, seconds: float | None = None) -> dict:
    """Deletes every demo community, publication, handle and follow, and what people did on the demo posts."""
    from firebase_admin import firestore
    from smartcloud.communities import backend
    be = be or backend.get()
    db = be.db
    gone = {"done": True}
    out_of_time = _clock(seconds)
    pubs = _demo_ids(db, "publications")
    cids = _demo_ids(db, "communities")
    n = 0
    removed = 0
    for pid in pubs:
        if out_of_time():
            gone.update(done=False, publications=removed, activity=n)
            return gone
        removed += 1
        p = db.collection("publications").document(pid).get().to_dict() or {}
        for coll in ("saves", "reactions", "passages", "discussions", "notes"):
            for s in db.collection(coll).where(filter=firestore.FieldFilter("publication_id", "==", pid)).stream():
                s.reference.delete(); n += 1
        db.collection("outbox").document(f"pub_{pid}").delete()
        for blob in (p.get("storage_path"), f"communities/{p.get('community_id')}/publications/{pid}/blocks.json",
                     f"communities/{p.get('community_id')}/publications/{pid}/cover"):
            if blob:
                try:
                    be.delete_blob(blob)
                except Exception:  # noqa: BLE001 - already gone
                    pass
        db.collection("publications").document(pid).delete()
    gone["publications"], gone["activity"] = len(pubs), n
    follows = 0
    for cid in cids:
        if out_of_time():
            gone.update(done=False, communities=0, follows=follows)
            return gone
        for s in db.collection("follows").where(filter=firestore.FieldFilter("community_id", "==", cid)).stream():
            s.reference.delete(); follows += 1
        db.collection("communities").document(cid).delete()
    gone["communities"], gone["follows"] = len(cids), follows
    hs = _demo_ids(db, "handles")
    for h in hs:
        db.collection("handles").document(h).delete()
    gone["handles"] = len(hs)
    # made-up people: their follows (counters on real accounts kept honest), then the people themselves
    edges = 0
    for e in db.collection("people_follows").where(filter=firestore.FieldFilter("demo", "==", True)).stream():
        d = e.to_dict()
        for uid, field in ((d.get("follower"), "following_people"), (d.get("followee"), "followers_people")):
            if uid and not uid.startswith("demo-person-"):
                db.collection("users").document(uid).set({field: firestore.Increment(-1)}, merge=True)
        e.reference.delete(); edges += 1
    gone["people_follows"] = edges
    ppl = [u for u in _demo_ids(db, "users") if u.startswith("demo-person-")]
    for u in ppl:
        db.collection("users").document(u).delete()
    gone["people"] = len(ppl)
    for s in db.collection("counters").where(filter=firestore.FieldFilter("__name__", ">=", db.collection("counters").document(DEMO_UID + "_"))) \
            .where(filter=firestore.FieldFilter("__name__", "<", db.collection("counters").document(DEMO_UID + "`"))).stream():
        s.reference.delete()
    return gone


def status(be=None) -> dict:
    from smartcloud.communities import backend
    db = (be or backend.get()).db
    return {k: len(_demo_ids(db, k)) for k in ("communities", "publications", "handles", "follows", "users", "people_follows")}


def main(argv: list[str]) -> int:
    from smartcloud.communities import backend
    backend.set_backend(backend.Backend(pusher=type("P", (), {"send_topic": lambda *a: None,
                                                              "send_tokens": lambda *a: []})()))
    cmd = argv[1] if len(argv) > 1 else "status"
    if cmd == "people":
        print("people", people(argv[2]))
        print("status", status())
        return 0
    if cmd == "link":
        print("link", link(argv[2]))
        print("status", status())
        return 0
    if cmd == "crowd":
        out = {"first": apply(), "crowd": crowd(), "keywords": backfill_keywords()}
    else:
        out = {"apply": apply, "remove": remove, "status": status, "keywords": backfill_keywords}[cmd]()
    print("accounts", len(_testers()))
    print(cmd, out)
    print("status", status())
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
