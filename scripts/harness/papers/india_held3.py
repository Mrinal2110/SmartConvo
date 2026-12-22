"""A third set of made-up Indian papers of further kinds, written after the engine was frozen at 04ccfeb. First run counts."""
import sys; sys.path.insert(0,'/tmp/work/bench')
from mk import write
d={}
d['challan']=([[(150,'STATE TRAFFIC POLICE - e-CHALLAN',12,1)],'---',[(45,'Challan No.'),(170,'MP04 2611 7750 21'),(330,'Vehicle No.'),(440,'MP 04 SK 7719')],[(45,'Violator'),(170,'Deepak Raikwar'),(330,'Offence Date'),(440,'11-11-2026 18:42')],[(45,'Place'),(170,'Board Office Square, Bhopal'),(330,'Challan Date'),(440,'12-11-2026')],[(45,'Offence'),(170,'Riding without helmet'),(330,'Fine'),(440,'Rs. 500')],'---','Pay the fine online or at any traffic police station by 10-01-2027.','Unpaid challans are sent to the virtual court.'],
"""date|When did the offence happen?|D:11-11-2026
date|When was the challan issued?|D:12-11-2026
date|What is the last date to pay the fine?|D:10-01-2027
amount|How much is the fine?|N:500
other|What was the offence?|helmet
other|Where did it happen?|Board Office
name|Who is the violator?|Deepak Raikwar
other|What is the vehicle number?|MP 04 SK 7719
trap|What is the officer's phone number?|-""")
d['gold-loan']=([[(45,'Kaveri Gold Finance Ltd.',13,1),(400,'PAWN TICKET',11,1)],[(45,'Hosur Road Branch, Bengaluru',9)],None,[(45,'Ticket No: GL/HSR/20981'),(330,'Loan Date: 03 Sep 2026')],[(45,'Borrower: Mrs. Fathima Begum'),(330,'Mobile: 98450 11223')],None,[(45,'Item',9,1),(210,'Gross Wt (g)',9,1),(320,'Net Wt (g)',9,1),(430,'Purity',9,1)],[(45,'Bangles (2)'),(210,'24.80'),(320,'23.90'),(430,'22K')],[(45,'Chain (1)'),(210,'12.10'),(320,'11.75'),(430,'22K')],None,[(45,'Loan amount'),(250,': Rs. 1,45,000')],[(45,'Interest'),(250,': 1.10% per month')],[(45,'Due date for redemption'),(250,': 02 Sep 2027')],None,'If the loan is not redeemed within the due date, the ornaments may be auctioned after notice.'],
"""date|When was the gold loan taken?|D:03-09-2026
date|By when do I have to redeem the gold?|D:02-09-2027
amount|What is the loan amount?|N:145000
other|What is the interest rate?|1.10
name|Who took the loan?|Fathima
other|What is the ticket number?|GL/HSR/20981
other|What is the net weight of the chain?|11.75
trap|What is the processing fee?|-""")
d['wedding']=([[(200,'Shubh Vivah',15,1)],None,[(130,'Smt. Kusum & Shri Devendra Pathak')],[(130,'request the pleasure of your company on the wedding of their daughter')],[(220,'Ananya',14,1)],[(240,'with',9)],[(220,'Siddharth',14,1)],[(130,'(son of Smt. Leela & Shri Prakash Dubey)')],None,[(130,'on Friday, 12th February 2027')],[(130,'at Raj Mahal Gardens, Civil Lines, Jabalpur')],None,[(60,'Haldi: 11th February, 10 am onwards'),(330,'Baraat: 12th February, 7 pm')],[(60,'Reception: 14th February 2027, 7:30 pm'),(330,'RSVP: 94251 66778')]],
"""date|When is the wedding?|D:12-02-2027
date|When is the reception?|D:14-02-2027
date|What time does the baraat arrive?|7 pm
other|Where is the wedding?|Raj Mahal
name|Who is the groom?|Siddharth
other|What is the RSVP number?|94251 66778
trap|What is the dress code?|-""")
d['interview']=([[(45,'DECCAN WATER SUPPLY BOARD',12,1)],'Recruitment Cell, 4th Floor, Jal Bhavan, Hyderabad 500004',None,[(45,'No. DWSB/REC/2026/118'),(400,'Dt: 02-12-2026')],None,'To','Sri K. Raghavendra Rao','H.No. 3-4-512, Barkatpura, Hyderabad','','Sub: Interview for the post of Assistant Engineer (Civil) - reg.','','With reference to your application dated 05-10-2026, you are requested to attend the interview on','21-12-2026 at 10.30 a.m. at the above address. Bring all original certificates and two photographs.','Candidates reporting after 11.00 a.m. will not be interviewed.','','Sd/-','M. Sujatha','Deputy Secretary (Recruitment)'],
"""date|When is the interview?|D:21-12-2026
date|What time is the interview?|10.30
date|What is the date of this letter?|D:02-12-2026
date|When did the candidate apply?|D:05-10-2026
other|Which post is the interview for?|Assistant Engineer
name|Who signed the letter?|Sujatha
name|Who is the candidate?|Raghavendra
trap|What is the salary offered?|-""")
d['job-card']=([[(45,'SPEEDWELL MOTORS',14,1),(370,'SERVICE JOB CARD',11,1)],'---',[(45,'Job Card No'),(150,': 8842'),(310,'Reg. No'),(410,': TN 09 CB 3345')],[(45,'Customer'),(150,': V. Meenakshi'),(310,'Model'),(410,': Swift VXi')],[(45,'Received on'),(150,': 14-12-2026 09:40'),(310,'KM Reading'),(410,': 38,412')],[(45,'Promised Delivery'),(150,': 15-12-2026 18:00'),(310,'Advisor'),(410,': Prabhu S')],'---',[(45,'Sl',9,1),(80,'Work',9,1),(330,'Parts',9,1),(420,'Labour',9,1)],[(45,'1'),(80,'Engine oil and filter change'),(330,'2,150'),(420,'350')],[(45,'2'),(80,'Front brake pads'),(330,'1,980'),(420,'600')],[(45,'3'),(80,'Wheel alignment'),(330,'0'),(420,'450')],'---',[(300,'Estimated total',9.5,1),(420,'5,530',9.5,1)],'Next service due: 14-06-2027 or 48,000 km, whichever is earlier.'],
"""date|When was the car given for service?|D:14-12-2026
date|When will the car be ready?|D:15-12-2026
date|When is the next service due?|D:14-06-2027
amount|What is the estimated total?|N:5530
other|What is the kilometre reading?|38,412||38412
name|Who is the service advisor?|Prabhu
name|Who is the customer?|Meenakshi
trap|What is the insurance expiry date?|-""",'scan')
d['cheque-return']=([[(45,'UTKAL COMMERCIAL BANK',13,1)],[(45,'Cheque Return Memo',11,1),(400,'Date 19/11/2026')],None,'Dear Customer,','We regret to inform you that the under-mentioned cheque deposited by you on 17/11/2026 has been','returned unpaid.',None,[(45,'Cheque No.',9,1),(130,'Cheque Date',9,1),(230,'Drawn On',9,1),(350,'Amount',9,1),(440,'Reason',9,1)],[(45,'004518'),(130,'15/11/2026'),(230,'Mahanadi Bank'),(350,'62,300.00'),(440,'Funds insufficient')],None,'A return charge of Rs. 354.00 has been debited to your account XXXXXX7741 on 19/11/2026.',None,'For Utkal Commercial Bank','Authorised Signatory'],
"""date|What is the date of the cheque?|D:15-11-2026
date|When was the cheque deposited?|D:17-11-2026
date|When was this memo issued?|D:19-11-2026
amount|What is the cheque amount?|N:62300
amount|How much is the return charge?|N:354
other|Why was the cheque returned?|insufficient
other|What is the cheque number?|004518
trap|What is the account holder's name?|-""")
d['timetable']=([[(160,'VIVEKANANDA PUBLIC SCHOOL',12,1)],[(170,'Annual Examination Date Sheet - Class IX',10,1)],None,[(45,'Date',9,1),(160,'Day',9,1),(270,'Subject',9,1),(420,'Time',9,1)],[(45,'01/03/2027'),(160,'Monday'),(270,'English'),(420,'9:00 - 12:00')],[(45,'04/03/2027'),(160,'Thursday'),(270,'Mathematics'),(420,'9:00 - 12:00')],[(45,'08/03/2027'),(160,'Monday'),(270,'Science'),(420,'9:00 - 12:00')],[(45,'11/03/2027'),(160,'Thursday'),(270,'Social Science'),(420,'9:00 - 12:00')],[(45,'15/03/2027'),(160,'Monday'),(270,'Hindi'),(420,'9:00 - 11:00')],None,'Results will be declared on 29/03/2027. The new session begins on 05/04/2027.'],
"""date|When is the maths exam?|D:04-03-2027
date|When is the Hindi paper?|D:15-03-2027
date|Which exam is on 8 March?|=Science
date|When will the results be declared?|D:29-03-2027
date|When does the new session start?|D:05-04-2027
name|Which school is this?|VIVEKANANDA
trap|What is the exam fee?|-""")
d['legal-notice']=([[(45,'ADV. RUKHSANA SHEIKH',12,1)],'Chamber No. 214, District Court, Pune','',[(45,'By Registered Post A.D.'),(400,'7 October 2026')],'','To,','M/s Trident Buildcon,','Baner, Pune 411045','','Subject: Notice for refund of booking amount','','Under instructions from my client Mr. Ajit Deshpande, I state as under:','','1. My client booked Flat No. 703 in your project on 18 January 2025 and paid Rs. 3,00,000 as booking amount.','2. You promised possession by 31 March 2026 but have failed to complete the building.','3. You are hereby called upon to refund the amount with interest at 12% per annum within 15 days of receipt','of this notice, failing which my client will approach the consumer commission.','','Rukhsana Sheikh','Advocate'],
"""date|What is the date of the notice?|D:07-10-2026
date|When was the flat booked?|D:18-01-2025
date|By when was possession promised?|D:31-03-2026
amount|How much was the booking amount?|N:300000
name|Who sent the notice?|Rukhsana
name|Who is the client?|Ajit Deshpande
other|What is the flat number?|703
trap|What is the flat's total price?|-""")
d['gym']=(['IRON TEMPLE FITNESS','Shop 14, Sector 22 Market, Noida','','MEMBERSHIP RECEIPT','','Receipt#: 3307','Member: Tanvi Malhotra','Plan: Quarterly','Joined: 09.11.2026','Valid upto: 08.02.2027','','Membership      4500.00','Registration     500.00','Less discount    300.00','Net paid        4700.00','Mode: UPI','','Fees once paid are not refundable.'],
"""date|When does the membership expire?|D:08-02-2027
date|When did the membership start?|D:09-11-2026
amount|How much was paid?|N:4700
amount|How much discount was given?|N:300
name|Who is the member?|Tanvi
other|Which plan is it?|Quarterly
other|How was it paid?|UPI
trap|What is the trainer's name?|-""",'txt')
d['tax-intimation']=([[(45,'INCOME TAX DEPARTMENT',12,1),(400,'Intimation u/s 143(1)')],'---',[(45,'Name'),(200,'HARISH CHANDRA JOSHI')],[(45,'PAN'),(200,'AFKPJ8812Q')],[(45,'Assessment Year'),(200,'2026-27')],[(45,'Date of filing'),(200,'22/07/2026')],[(45,'Date of processing'),(200,'16/09/2026')],'---',[(45,'Particulars',9,1),(260,'As per return',9,1),(400,'As computed',9,1)],[(45,'Gross total income'),(260,'11,42,300'),(400,'11,42,300')],[(45,'Total tax liability'),(260,'61,850'),(400,'61,850')],[(45,'TDS'),(260,'70,400'),(400,'70,400')],[(45,'Refund due'),(260,'8,550'),(400,'8,550')],None,'The refund will be credited to your bank account ending 2290 within 30 days.'],
"""date|When was the return filed?|D:22-07-2026
date|When was it processed?|D:16-09-2026
amount|How much refund is due?|N:8550
amount|What is the TDS amount?|N:70400
other|What is the assessment year?|2026-27
other|What is the PAN?|AFKPJ8812Q
name|Whose return is this?|HARISH
trap|What is the mobile number?|-""",'scan')
d['passport']=([[(45,'REPUBLIC OF INDIA',12,1),(400,'Passport No.',8)],[(45,'Type',8),(120,'Country Code',8),(400,'V8841027')],[(45,'P'),(120,'IND')],[(45,'Surname',8)],[(45,'FERNANDES')],[(45,'Given Name(s)',8)],[(45,'ALISHA MARIA')],[(45,'Nationality',8),(180,'Sex',8),(260,'Date of Birth',8)],[(45,'INDIAN'),(180,'F'),(260,'27/02/1994')],[(45,'Place of Birth',8)],[(45,'MARGAO, GOA')],[(45,'Place of Issue',8)],[(45,'PANAJI')],[(45,'Date of Issue',8),(260,'Date of Expiry',8)],[(45,'19/06/2023'),(260,'18/06/2033')]],
"""date|What is the date of birth?|D:27-02-1994
date|When does the passport expire?|D:18-06-2033
date|When was the passport issued?|D:19-06-2023
other|What is the passport number?|V8841027
other|What is the place of birth?|MARGAO
name|What is the surname?|FERNANDES
trap|What is the father's name?|-""",'scan')
d['rd-letter']=([[(45,'Sahyadri Co-operative Credit Society Ltd.',12,1)],'Karad, Dist. Satara',None,[(400,'Date: 21 Dec 2026')],'Mr. Yusuf Tamboli','Member No. 6190',None,'Sub: Maturity of Recurring Deposit No. RD-20877',None,'Dear Sir,','Your recurring deposit of Rs. 3,000 per month opened on 10 Jan 2024 will mature on 10 Jan 2027.','The maturity amount will be Rs. 1,21,640. Please submit the original receipt at least 3 days before','maturity. If no instruction is received, the amount will be renewed for 12 months.',None,'Yours faithfully,',None,'Sangeeta Jagtap','Branch Manager'],
"""date|When does the RD mature?|D:10-01-2027
date|When was the RD opened?|D:10-01-2024
date|When was this letter written?|D:21-12-2026
amount|What is the maturity amount?|N:121640
amount|How much is the monthly deposit?|N:3000
other|What is the RD number?|RD-20877
other|What is the member number?|6190
name|Who signed the letter?|Sangeeta
trap|What is the interest rate?|-""")
write('india-held3',d)
