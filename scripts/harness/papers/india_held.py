"""Made-up Indian papers of kinds NOT in india_dev.py, written after the engine was frozen for this round. First run counts."""
import sys; sys.path.insert(0,'/tmp/work/bench')
from mk import write
d={}
d['water-bill']=([[(150,'NAGAR JAL BOARD, WATER SUPPLY WING',12,1)],[(230,'Water & Sewerage Bill',10,1)],'---',
 [(45,'K.No.'),(150,'221098/45-A'),(330,'Date of Bill'),(450,'07.12.2026')],[(45,'Name'),(150,'SMT. USHA RANI BANSAL'),(330,'Billing Cycle'),(450,'Oct-Nov 2026')],[(45,'Ward / Zone'),(150,'14 / North'),(330,'Pay By'),(450,'22.12.2026')],[(45,'Meter No.'),(150,'WM-778120'),(330,'Connection'),(450,'Domestic')],'---',
 [(45,'Water charges'),(450,'412.00')],[(45,'Sewerage charges'),(450,'144.20')],[(45,'Meter rent'),(450,'20.00')],[(45,'Rebate'),(450,'-15.00')],[(45,'Amount payable by due date',10,1),(450,'561.00',10,1)],[(45,'Amount payable after due date'),(450,'617.00')],None,'Previous payment of Rs. 498.00 was received on 19.10.2026.'],
"""date|What is the date of this bill?|D:07-12-2026
date|What is the last date for payment?|D:22-12-2026
date|When was the previous payment received?|D:19-10-2026
amount|How much do I have to pay before the due date?|N:561
amount|How much will it be if I pay late?|N:617
amount|How much are the sewerage charges?|N:144.20
name|In whose name is the bill?|USHA RANI
other|What is the meter number?|WM-778120
trap|What is the security deposit?|-""")
d['broadband']=([[(45,'SkyFibre Networks Pvt. Ltd.',13,1)],[(45,'TAX INVOICE',10,1),(360,'Invoice No: SF/26-27/90817')],[(360,'Invoice Date: 01/12/2026')],[(360,'Due Date: 10/12/2026')],None,'Bill To:','Deepak Pillai','TC 14/882, Pattom, Thiruvananthapuram 695004','User ID: deepak.p_4471',None,[(45,'Plan',9,1),(200,'Service Period',9,1),(400,'Charges (Rs)',9,1)],[(45,'Fibre 200 Mbps'),(200,'01/12/2026 to 31/12/2026'),(400,'799.00')],None,[(300,'Taxable value'),(450,'799.00')],[(300,'CGST @9%'),(450,'71.91')],[(300,'SGST @9%'),(450,'71.91')],[(300,'Round off'),(450,'0.18')],[(300,'Invoice Total',10,1),(450,'943.00',10,1)],None,'Service will be suspended if payment is not received by the due date.'],
"""date|When was the invoice raised?|D:01-12-2026
date|By when must I pay?|D:10-12-2026
date|Until when is the service paid for?|D:31-12-2026
amount|What is the total bill amount?|N:943
other|What is the invoice number?|SF/26-27/90817
other|What is my user ID?|deepak.p_4471
name|Which company sent the bill?|SkyFibre
name|Who is the customer?|Deepak Pillai
trap|What is the router rent?|-""")
d['flight']=([[(45,'E-TICKET ITINERARY / RECEIPT',12,1),(400,'IndiJet Airways',11,1)],None,[(45,'Booking Ref (PNR): QX7L2M'),(330,'Date of issue: 14 Nov 2026')],[(45,'Passenger: Ms. Ritika Bose'),(330,'E-ticket no: 312-2409988712')],'---',[(45,'Flight',9,1),(110,'From',9,1),(230,'To',9,1),(350,'Departs',9,1),(460,'Arrives',9,1)],[(45,'6J 2134'),(110,'Kolkata (CCU)'),(230,'Pune (PNQ)'),(350,'03 Jan 2027 06:15'),(460,'03 Jan 2027 08:55')],'---',[(45,'Baggage: 15 kg check-in, 7 kg cabin')],[(45,'Base fare'),(300,'INR 4,850')],[(45,'Taxes and fees'),(300,'INR 1,123')],[(45,'Total paid'),(300,'INR 5,973')],None,'Web check-in opens 48 hours before departure. Please reach the airport by 04:15.'],
"""date|When is the flight?|D:03-01-2027
date|When was the ticket issued?|D:14-11-2026
date|What time does the flight leave?|06:15
date|What time does it land?|08:55
amount|What is the total amount paid?|N:5973
amount|What is the base fare?|N:4850
other|What is the PNR?|QX7L2M
name|Who is the passenger?|Ritika Bose
trap|What is the seat number?|-""")
d['hotel']=([[(45,'Hotel Lake Palace Residency',14,1)],'Fateh Sagar Road, Udaipur 313001  |  Tel 0294 2441188',None,[(45,'BOOKING CONFIRMATION',11,1)],None,'Dear Mr. Anil Deshmukh,','Thank you for choosing us. Your reservation is confirmed as below.',None,'Confirmation number ........ HLP-55291','Check-in ................... Fri, 25 Dec 2026, after 2:00 PM','Check-out .................. Mon, 28 Dec 2026, before 11:00 AM','Room type .................. Deluxe Lake View','Guests ..................... 2 adults, 1 child','Rate per night ............. Rs. 6,400','Total for 3 nights ......... Rs. 19,200','Advance received ........... Rs. 5,000 on 02 Dec 2026',None,'Free cancellation until 20 Dec 2026. After that one night will be charged.'],
"""date|When do I check in?|D:25-12-2026
date|What is the check-out date?|D:28-12-2026
date|When did I pay the advance?|D:02-12-2026
date|Until when can I cancel for free?|D:20-12-2026
amount|How much is the room per night?|N:6400
amount|What is the total?|N:19200
amount|How much advance was paid?|N:5000
other|What is the confirmation number?|HLP-55291
name|Which hotel is this?|Lake Palace
trap|What is the wifi password?|-""")
d['puc']=([[(150,'POLLUTION UNDER CONTROL CERTIFICATE',12,1)],[(180,'Transport Department, Government of Maharashtra',9)],'---',[(45,'Certificate SL. No. : MH01200450031877')],[(45,'Registration No. : MH 12 QR 8841')],[(45,'Date of Registration : 11/Sep/2019')],[(45,'Fuel : PETROL')],[(45,'Date of Testing : 29/11/2026')],[(45,'Time : 17:42:10')],[(45,'Validity upto : 28/11/2027')],[(45,'Fees : Rs. 100.00')],'---',[(45,'CO at idling: measured 0.12, limit 0.50')],[(45,'Result: PASS')]],
"""date|When was the vehicle tested?|D:29-11-2026
date|When does the PUC expire?|D:28-11-2027
date|When was the vehicle registered?|D:11-09-2019
amount|What was the fee?|N:100
other|What is the vehicle number?|MH 12 QR 8841
other|What fuel does it use?|PETROL
trap|What is the chassis number?|-""",'scan')
d['rc-card']=([[(150,'CERTIFICATE OF REGISTRATION',12,1)],[(45,'Regn. No',8.5),(200,'Date of Regn.',8.5),(350,'Regn. Validity',8.5)],[(45,'TN 09 BZ 3307',9.5,1),(200,'19-Jun-2021',9.5,1),(350,'18-Jun-2036',9.5,1)],None,[(45,'Chassis No',8.5),(300,'Engine / Motor No',8.5)],[(45,'MA3EJKD1S00482215',9.5,1),(300,'G10BN7712096',9.5,1)],None,[(45,'Owner Name',8.5),(300,'Son / Wife / Daughter of',8.5)],[(45,'S MURUGESAN',9.5,1),(300,'K SELVARAJ',9.5,1)],None,[(45,'Fuel',8.5),(200,'Colour',8.5),(350,'Seating Capacity',8.5)],[(45,'PETROL/CNG',9.5,1),(200,'PEARL WHITE',9.5,1),(350,'5',9.5,1)]],
"""date|When was the car registered?|D:19-06-2021
date|Till when is the registration valid?|D:18-06-2036
name|Who is the owner?|MURUGESAN
other|What is the chassis number?|MA3EJKD1S00482215
other|What is the colour of the car?|PEARL WHITE
other|What is the registration number?|TN 09 BZ 3307
trap|What is the insurance expiry date?|-""")
d['sale-deed']=(["                                              SALE DEED",None,'THIS DEED OF ABSOLUTE SALE is executed at Bengaluru on this 21st day of September 2026','BY',None,'Mr. RAMESH KULKARNI, son of Mr. Vasant Kulkarni, aged 58 years, residing at No. 7, 2nd Main,','Malleshwaram, Bengaluru, hereinafter referred to as the VENDOR,','AND','Mrs. SHALINI HEGDE, wife of Mr. Arun Hegde, aged 41 years, residing at Jayanagar, Bengaluru,','hereinafter referred to as the PURCHASER.',None,'WHEREAS the Vendor acquired the schedule property under a sale deed dated 14-03-2008 registered','as document No. 2231/2007-08.',None,'AND WHEREAS the parties entered into an agreement to sell dated 02-07-2026 for a total sale','consideration of Rs. 92,50,000/- (Rupees Ninety Two Lakhs Fifty Thousand only).',None,'1. The Purchaser has paid a sum of Rs. 10,00,000/- as advance on 02-07-2026.','2. Vacant possession shall be handed over on or before 15-10-2026.'],
"""date|When was the sale deed executed?|D:21-09-2026
date|When was the agreement to sell signed?|D:02-07-2026
date|When will possession be handed over?|D:15-10-2026
amount|What is the sale consideration?|N:9250000
amount|How much advance was paid?|N:1000000
name|Who is the purchaser?|SHALINI
name|Who is the vendor?|RAMESH
trap|What is the stamp duty?|-""")
d['relieving']=([[(45,'Nimbus Softworks India Pvt Ltd',13,1)],'Plot 21, HITEC City, Hyderabad 500081',None,[(400,'Date: 30/09/2026')],None,[(200,'TO WHOMSOEVER IT MAY CONCERN',10,1)],None,'This is to certify that Ms. Pooja Nambiar (Employee ID: NS-2291) was employed with us from','04/02/2022 to 30/09/2026. Her last held designation was Lead QA Analyst.',None,'She resigned from the services of the company vide her letter dated 01/08/2026 and has been relieved','from her duties at the close of working hours on 30/09/2026.',None,'We wish her all the best in her future endeavours.',None,'For Nimbus Softworks India Pvt Ltd',None,'Rajat Malhotra','Senior Manager - HR Operations'],
"""date|What is the date of the letter?|D:30-09-2026
date|When did she join the company?|D:04-02-2022
date|What was her last working day?|D:30-09-2026
date|When did she resign?|D:01-08-2026
name|Who signed this letter?|Rajat Malhotra
name|Which company issued this letter?|Nimbus
other|What was her designation?|Lead QA Analyst
other|What is the employee ID?|NS-2291
trap|What was her salary?|-""")
d['lic-receipt']=([[(140,'BHARAT JEEVAN LIFE INSURANCE CORPORATION',12,1)],[(200,'RENEWAL PREMIUM RECEIPT',10,1)],'---',[(45,'Receipt No. 88123007'),(330,'Date & Time: 05/12/2026 11:20')],[(45,'Policy No. 714520998'),(330,'Sum Assured: 5,00,000')],[(45,'Life Assured: GOPAL KRISHNA IYER')],[(45,'Date of Commencement: 28/12/2014'),(330,'Mode: Yearly')],[(45,'Instalment Premium: 24,336.00'),(330,'GST: 547.56')],[(45,'Late Fee: 0.00'),(330,'Total Amount: 24,883.56')],[(45,'Due From - To: 12/2026 - 12/2026'),(330,'Next Due: 28/12/2027')],'---',[(45,'Cheques are subject to realisation.')]],
"""date|When was the premium paid?|D:05-12-2026
date|When is the next premium due?|D:28-12-2027
date|When did the policy start?|D:28-12-2014
amount|What is the total amount paid?|N:24883.56
amount|What is the sum assured?|N:500000
name|Whose policy is this?|GOPAL KRISHNA
other|What is the policy number?|714520998
trap|What is the maturity date?|-""",'scan')
d['health-policy']=([[(45,'Arogya Shield Health Insurance Co. Ltd.',12,1)],[(45,'POLICY SCHEDULE',10,1)],None,[(45,'Policy Number:',9,1),(180,'AS/FH/2026/0099812'),(340,'Plan:',9,1),(440,'Family Floater Gold')],[(45,'Proposer:',9,1),(180,'Mr. Vikas Chauhan'),(340,'Sum Insured:',9,1),(440,'Rs. 10,00,000')],[(45,'Policy Start Date:',9,1),(180,'16-Aug-2026 00:00'),(340,'Policy End Date:',9,1),(440,'15-Aug-2027 23:59')],None,[(45,'Insured Person',9,1),(200,'Date of Birth',9,1),(320,'Relationship',9,1),(440,'Pre-existing',9,1)],[(45,'Vikas Chauhan'),(200,'03-May-1984'),(320,'Self'),(440,'None')],[(45,'Neha Chauhan'),(200,'22-Oct-1986'),(320,'Spouse'),(440,'Thyroid')],[(45,'Aryan Chauhan'),(200,'09-Jan-2014'),(320,'Son'),(440,'None')],None,[(45,'Basic premium'),(440,'Rs. 21,480')],[(45,'GST'),(440,'Rs. 3,866')],[(45,'Total premium',9.5,1),(440,'Rs. 25,346',9.5,1)],None,'Pre-existing diseases are covered after a waiting period of 36 months.'],
"""date|When does the policy start?|D:16-08-2026
date|When does the cover end?|D:15-08-2027
date|What is Neha's date of birth?|D:22-10-1986
amount|What is the total premium?|N:25346
amount|What is the sum insured?|N:1000000
name|Who is the proposer?|Vikas Chauhan
other|What is the policy number?|AS/FH/2026/0099812
other|How long is the waiting period?|36 months
trap|What is the room rent limit?|-""")
d['admission']=(['SARASWATI INSTITUTE OF ENGINEERING','Kakinada, Andhra Pradesh','','Ref: SIE/ADM/2026/1187                              Date: 24.06.2026','','To','Mr. Harsha Vardhan Reddy','','Sub: Provisional admission to B.Tech (Computer Science), 2026-27','','Dear Candidate,','','We are happy to inform you that you have been provisionally selected for admission. You are','required to report at the college with original certificates on 08.07.2026 at 9.30 a.m.','','The first year fee of Rs. 1,12,500 must be paid on or before 03.07.2026, failing which the seat','will be allotted to the next candidate.','','Classes commence on 20.07.2026. Hostel accommodation is subject to availability.','','Yours sincerely,','','Dr. P. Lalitha','Principal'],
"""date|When was this letter issued?|D:24-06-2026
date|When do classes begin?|D:20-07-2026
date|What is the last date to pay the fee?|D:03-07-2026
date|When should I report to the college?|D:08-07-2026
amount|How much is the first year fee?|N:112500
name|Who is the principal?|Lalitha
name|Which college is this from?|SARASWATI
trap|What is the hostel fee?|-""",'txt')
d['birth-cert']=([[(170,'GOVERNMENT OF WEST BENGAL',10,1)],[(200,'CERTIFICATE OF BIRTH',12,1)],[(130,'(Issued under Section 12 of the Registration of Births and Deaths Act, 1969)',8)],'---',[(45,'Name'),(180,': ANANYA GHOSH')],[(45,'Sex'),(180,': FEMALE')],[(45,'Date of Birth'),(180,': 17/08/2024')],[(45,'Place of Birth'),(180,': DISTRICT HOSPITAL, HOWRAH')],[(45,'Name of Mother'),(180,': MOUMITA GHOSH')],[(45,'Name of Father'),(180,': SUBRATA GHOSH')],[(45,'Registration Number'),(180,': B-2024/19-00871')],[(45,'Date of Registration'),(180,': 26/08/2024')],[(45,'Date of Issue'),(180,': 02/09/2024')],'---',[(330,'Registrar of Births and Deaths')]],
"""date|When was she born?|D:17-08-2024
date|When was the birth registered?|D:26-08-2024
date|When was the certificate issued?|D:02-09-2024
name|What is the mother's name?|MOUMITA
name|What is the child's name?|ANANYA
other|Where was she born?|HOWRAH
other|What is the registration number?|B-2024/19-00871
trap|What is the blood group?|-""")
d['amc']=([[(45,'CoolCare Services',13,1),(330,'Annual Maintenance Contract',10,1)],None,[(45,'Contract No'),(170,'CC-AMC-3310'),(330,'Contract Date'),(450,'06 Apr 2026')],[(45,'Customer'),(170,'Mrs. Farida Contractor'),(330,'Valid From'),(450,'10 Apr 2026')],[(45,'Phone'),(170,'98330 45120'),(330,'Valid To'),(450,'09 Apr 2027')],None,[(45,'Equipment',9,1),(220,'Qty',9,1),(300,'Rate',9,1),(430,'Amount',9,1)],[(45,'Split AC 1.5 ton'),(220,'2'),(300,'2,400.00'),(430,'4,800.00')],[(45,'Water purifier'),(220,'1'),(300,'1,950.00'),(430,'1,950.00')],[(300,'Total',9.5,1),(430,'6,750.00',9.5,1)],None,'The contract covers four preventive visits. Next service visit: 12 Jul 2026.','Gas refilling is charged extra.'],
"""date|When was the contract signed?|D:06-04-2026
date|When does the AMC end?|D:09-04-2027
date|From when is it valid?|D:10-04-2026
date|When is the next service visit?|D:12-07-2026
amount|What is the total amount?|N:6750
name|Who is the customer?|Farida
other|What is the contract number?|CC-AMC-3310
trap|What is the discount?|-""")
d['pharmacy']=([[(200,'SRI BALAJI MEDICALS',12,1)],[(150,'18, Gandhi Bazaar, Mysuru. Ph: 0821-2445566',8.5)],[(45,'DL No: KA-MY1-20B-114'),(330,'GSTIN: 29ABCDE1234F1Z5')],'---',[(45,'Bill No: 6641'),(330,'Dt: 13-10-26  19:05')],[(45,'Patient: Mr. Joseph Mathew'),(330,'Dr: S. Kiran')],[(45,'Item',9,1),(200,'Batch',9,1),(280,'Exp',9,1),(340,'Qty',9,1),(430,'Amt',9,1)],[(45,'TAB PANTOP 40'),(200,'PT2261'),(280,'08/27'),(340,'15'),(430,'142.50')],[(45,'SYP COUGHEX'),(200,'CX091'),(280,'03/28'),(340,'1'),(430,'98.00')],'---',[(300,'Gross'),(430,'240.50')],[(300,'Disc 5%'),(430,'12.03')],[(300,'Rnd off'),(430,'-0.47')],[(300,'NET AMT',10,1),(430,'228.00',10,1)]],
"""date|What is the bill date?|D:13-10-2026
amount|How much did I pay?|N:228
name|Which shop is this bill from?|BALAJI
name|Who is the doctor?|Kiran
name|Who is the patient?|Joseph
other|What is the bill number?|6641
trap|What is the delivery charge?|-""",'scan')
write('india-held',d)
