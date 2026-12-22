import sys; sys.path.insert(0,'/tmp/work/bench')
from mk import write
d={}
d['power-bill']=([[(180,'SOUTHERN POWER DISTRIBUTION COMPANY LTD',12,1)],[(230,'ELECTRICITY BILL',11,1)],'---',
 [(45,'RR Number'),(170,'S4HL12877'),(330,'Bill Date'),(450,'04-11-2026')],[(45,'Consumer Name'),(170,'Lakshmi Narayana K'),(330,'Bill No'),(450,'11204587731')],
 [(45,'Address'),(170,'No 42, 3rd Cross, Vijayanagar'),(330,'Due Date'),(450,'19-11-2026')],[(45,'Tariff'),(170,'LT-2A'),(330,'Sanctioned Load'),(450,'3 kW')],'---',
 [(45,'Previous Reading Date'),(170,'03-10-2026'),(330,'Present Reading Date'),(450,'03-11-2026')],[(45,'Previous Reading'),(170,'8842'),(330,'Present Reading'),(450,'9056')],[(45,'Units Consumed'),(170,'214')],'---',
 [(45,'Fixed Charges'),(450,'330.00')],[(45,'Energy Charges'),(450,'1,391.00')],[(45,'Fuel Adjustment'),(450,'77.04')],[(45,'Tax'),(450,'125.19')],[(45,'Arrears'),(450,'0.00')],[(45,'Net Amount Payable',11,1),(440,'1,923.00',11,1)],None,'Pay on or before the due date to avoid disconnection. Last payment received 14-10-2026 Rs. 1,644.00'],
"""date|What is the bill date?|D:04-11-2026
date|When is the due date?|D:19-11-2026
date|When should I pay this by?|D:19-11-2026
date|When was the meter last read before this bill?|D:03-10-2026
date|When was the last payment made?|D:14-10-2026
amount|How much do I have to pay?|N:1923
amount|What are the energy charges?|N:1391
other|How many units were used?|214
name|Whose electricity bill is this?|Lakshmi Narayana
trap|What is the late payment fee?|-""")
d['mobile-bill']=([[(45,'Orbit Mobile Services Limited',13,1),(400,'Postpaid Bill',11,1)],None,'Mr. Farhan Qureshi','Flat 9B, Seaview Apartments, Bandra West','Mumbai 400050',None,
 [(45,'Mobile Number',9,1),(170,'Bill Number',9,1),(300,'Bill Date',9,1),(420,'Bill Period',9,1)],[(45,'98200 11223'),(170,'MB2611004417'),(300,'12 Nov 2026'),(420,'11 Oct - 10 Nov 2026')],None,
 [(45,'Previous Balance',9,1),(150,'Payments',9,1),(250,'Current Charges',9,1),(360,'Amount Due',9,1),(460,'Pay By',9,1)],[(45,'706.82'),(150,'706.82'),(250,'588.82'),(360,'588.82'),(460,'28 Nov 2026')],None,
 'Monthly rental (Freedom 499)                499.00','CGST 9%                                      44.91','SGST 9%                                      44.91',None,'A late fee of Rs. 100 applies if payment is received after the pay-by date.'],
"""date|When was this bill made?|D:12-11-2026
date|What is the last date to pay?|D:28-11-2026
date|What is the due date?|D:28-11-2026
date|What period does the bill cover?|11 Oct&&10 Nov 2026
amount|How much is due?|N:588.82
amount|What was the previous balance?|N:706.82
amount|What is the late fee?|N:100
other|What is the bill number?|MB2611004417
name|Who is the customer?|Farhan Qureshi""")
d['rent-agreement']=(["                                         RENTAL AGREEMENT",None,'This Rental Agreement is made and executed at Hyderabad on this the 5th day of June, 2026,','BETWEEN','Sri. Venkat Rao Pillalamarri, S/o. Late P. Subba Rao, aged about 61 years, residing at Plot 18,','Kukatpally, Hyderabad, hereinafter called the OWNER of the one part,','AND','Ms. Tanya D\'Souza, D/o. Mr. Alwyn D\'Souza, aged about 27 years, hereinafter called the TENANT','of the other part.',None,'NOW THIS AGREEMENT WITNESSETH AS FOLLOWS:','1. The tenancy shall be for a period of 11 (eleven) months commencing from 01.07.2026.','2. The Tenant shall pay a monthly rent of Rs. 18,500/- (Rupees Eighteen Thousand Five Hundred','   only) on or before the 5th of every English calendar month.','3. The Tenant has paid a sum of Rs. 55,500/- as interest-free refundable security deposit by','   UPI on 02.06.2026.','4. Either party may terminate this agreement by giving two months notice in writing.','5. The rent shall be enhanced by 8% on renewal.',None,'IN WITNESS WHEREOF the parties have signed on the day, month and year first above written.',None,[(45,'OWNER'),(400,'TENANT')]],
"""date|What is the date of the agreement?|D:05-06-2026
date|When was the agreement signed?|D:05-06-2026
date|When does the tenancy start?|D:01-07-2026
date|When does the rent agreement end?|D:31-05-2027||D:01-06-2027
date|When was the deposit paid?|D:02-06-2026
date|By which day of the month is rent due?|5th
amount|How much is the rent?|N:18500
amount|How much is the security deposit?|N:55500
name|Who is the tenant?|Tanya
name|Who is the owner?|Venkat Rao
other|What is the notice period?|two months||2 months
trap|What is the maintenance charge?|-""")
d['offer-letter']=([[(45,'BRIGHTPATH ANALYTICS PRIVATE LIMITED',12,1)],'Level 6, Prestige Towers, Chennai 600032',None,[(45,'Ref: BPA/HR/2026/0318'),(400,'18th August 2026')],None,'To,','Mr. Karthik Subramanian','12/4, Lake View Road, Coimbatore 641002',None,[(45,'Sub: Offer of Employment',10,1)],None,'Dear Karthik,',None,'With reference to your application and the interview held on 10th August 2026, we are pleased to','offer you the position of Senior Data Engineer in our Chennai office.',None,'Your annual cost to company will be Rs. 14,40,000 (Rupees Fourteen Lakhs Forty Thousand only).','You are requested to join us on or before 15th September 2026. You will be on probation for a','period of six months from your date of joining.',None,'This offer is valid till 25th August 2026, failing which it will stand withdrawn. Please return the','signed copy as a token of acceptance.',None,'For Brightpath Analytics Private Limited',None,'Meenakshi Raghavan','Head - Human Resources'],
"""date|What is the date of this letter?|D:18-08-2026
date|When do I have to join?|D:15-09-2026
date|What is the joining date?|D:15-09-2026
date|Until when is the offer valid?|D:25-08-2026
date|When was the interview?|D:10-08-2026
amount|What is the salary offered?|N:1440000
other|What is the job title?|Senior Data Engineer
other|How long is the probation?|six months||6 months
name|Who signed the letter?|Meenakshi
name|Which company sent this offer?|Brightpath
trap|What is the joining bonus?|-""")
d['fee-receipt']=([[(170,'ST. AGNES HIGHER SECONDARY SCHOOL',12,1)],[(230,'FEE RECEIPT',10,1)],'---',[(45,'Receipt No : 7719'),(380,'Date : 11/06/26')],[(45,'Name : Aarav Menon'),(380,'Class : VII - B')],[(45,'Admission No : 2019/554'),(380,'Term : I (Jun - Sep)')],'---',[(45,'Particulars',9,1),(430,'Amount (Rs.)',9,1)],[(45,'Tuition Fee'),(450,'21,000.00')],[(45,'Lab Fee'),(450,'1,800.00')],[(45,'Transport'),(450,'6,500.00')],[(45,'Late Fine'),(450,'200.00')],'---',[(45,'Total',9.5,1),(445,'29,500.00',9.5,1)],'Rupees Twenty Nine Thousand Five Hundred Only',None,'Paid by : Cheque No. 004512 dated 09/06/26, Federal Bank','Second term fee is payable before 10/10/26.'],
"""date|When was the fee paid?|D:11-06-2026||D:09-06-2026
date|What is the receipt date?|D:11-06-2026
date|What is the cheque date?|D:09-06-2026
date|When is the second term fee due?|D:10-10-2026
amount|What is the total fee paid?|N:29500
amount|How much is the transport fee?|N:6500
name|What is the student's name?|Aarav Menon
name|Which school is this from?|Agnes
other|Which class is the student in?|VII
trap|What is the hostel fee?|-""",'scan')
d['train-ticket']=([[(170,'Electronic Reservation Slip (ERS)',12,1)],None,[(45,'Booked from',8.5),(240,'Boarding At',8.5),(430,'To',8.5)],[(45,'KSR BENGALURU (SBC)',9.5,1),(240,'KSR BENGALURU (SBC)',9.5,1),(430,'CHENNAI EGMORE (MS)',9.5,1)],[(45,'Start Date* 22-Dec-2026',8.5),(240,'Departure* 22:40 22-Dec-2026',8.5),(430,'Arrival* 04:35 23-Dec-2026',8.5)],'---',
 [(45,'PNR',8.5),(240,'Train No./Name',8.5),(430,'Class',8.5)],[(45,'4521837760',9.5,1),(240,'12658 / CHENNAI MAIL',9.5,1),(430,'THIRD AC (3A)',9.5,1)],[(45,'Quota',8.5),(240,'Distance',8.5),(430,'Booking Date',8.5)],[(45,'GENERAL (GN)',9.5,1),(240,'359 KM',9.5,1),(430,'28-Nov-2026 10:14:52 HRS',9.5,1)],'---',[(45,'Passenger Details',9.5,1)],[(45,'#'),(70,'Name'),(200,'Age'),(260,'Gender'),(330,'Booking Status'),(450,'Current Status')],[(45,'1.'),(70,'NIKHIL RAO'),(200,'34'),(260,'M'),(330,'CNF/B2/17'),(450,'CNF/B2/17')],[(45,'2.'),(70,'DIVYA RAO'),(200,'31'),(260,'F'),(330,'CNF/B2/20'),(450,'CNF/B2/20')],'---',[(45,'Payment Details',9.5,1)],[(45,'Ticket Fare'),(300,'Rs. 1,310.00')],[(45,'IRCTC Convenience Fee (Incl. of GST)'),(300,'Rs. 35.40')],[(45,'Total Fare (all inclusive)'),(300,'Rs. 1,345.40')]],
"""date|When is the journey?|D:22-12-2026
date|What is the travel date?|D:22-12-2026
date|When was the ticket booked?|D:28-11-2026
date|When does the train arrive?|D:23-12-2026||04:35
date|What time does the train leave?|22:40
amount|What is the total fare?|N:1345.40
other|What is the PNR number?|4521837760
other|Which train is it?|12658||CHENNAI MAIL
name|Who are the passengers?|NIKHIL&&DIVYA
trap|What is the refund amount?|-""")
d['car-insurance']=([[(120,'SAHYADRI GENERAL INSURANCE COMPANY LIMITED',12,1)],[(150,'Private Car Package Policy - Certificate cum Schedule',10,1)],'---',[(45,'Policy No.'),(180,'3001/88124567/00/000'),(330,'Issued on'),(450,'27/02/2026')],[(45,'Insured'),(180,'MRS. HEMA CHANDRASEKHAR'),(330,'Agent'),(450,'P. Joseph')],[(45,'Period of Insurance'),(180,'From 00:00 Hrs of 03/03/2026 To Midnight of 02/03/2027')],'---',[(45,'Registration No.'),(180,'KL 07 CJ 4412'),(330,'Make / Model'),(450,'Maruti Baleno Zeta')],[(45,'Date of Registration'),(180,'15/02/2020'),(330,'Mfg. Year'),(450,'2020')],[(45,'Engine No.'),(180,'K12MN2201345'),(330,'Cubic Capacity'),(450,'1197')],[(45,'Insured Declared Value (IDV)'),(330,'Rs. 4,86,000')],'---',[(45,'Own Damage Premium'),(450,'5,912.00')],[(45,'Third Party Premium'),(450,'3,416.00')],[(45,'Net Premium'),(450,'9,328.00')],[(45,'GST @ 18%'),(450,'1,679.00')],[(45,'Total Premium',9.5,1),(450,'11,007.00',9.5,1)],None,'Nominee: Chandrasekhar P (Spouse)        Compulsory deductible: Rs. 1,000'],
"""date|When does the policy expire?|D:02-03-2027
date|When does the insurance start?|D:03-03-2026
date|What is the policy period?|D:03-03-2026&&D:02-03-2027
date|When was the policy issued?|D:27-02-2026
date|When was the car registered?|D:15-02-2020
amount|What is the total premium?|N:11007
amount|What is the IDV?|N:486000
name|Who is the insured?|HEMA
name|Who is the nominee?|Chandrasekhar P
other|What is the policy number?|3001/88124567
other|What is the car number?|KL 07 CJ 4412
trap|What is the no claim bonus?|-""")
d['card-statement']=([[(45,'Meridian Bank Credit Cards',13,1)],None,'MR ROHIT KHANNA','C-14 GREEN PARK EXTN','NEW DELHI 110016',None,[(45,'Card No'),(200,'4386 28XX XXXX 9012')],[(45,'Statement Date'),(200,'20/11/2026')],[(45,'Payment Due Date'),(200,'08/12/2026')],[(45,'Total Amount Due'),(200,'Rs 32,418.55')],[(45,'Minimum Amount Due'),(200,'Rs 1,621.00')],[(45,'Credit Limit'),(200,'Rs 3,00,000')],[(45,'Available Credit Limit'),(200,'Rs 2,67,581')],'---',[(45,'Date',9,1),(120,'Transaction Description',9,1),(450,'Amount (Rs)',9,1)],[(45,'25/10/2026'),(120,'PAYMENT RECEIVED THANK YOU'),(450,'18,204.00 Cr')],[(45,'28/10/2026'),(120,'BIG BAZAAR SAKET'),(450,'4,312.40')],[(45,'02/11/2026'),(120,'INDIAN OIL NEHRU PLACE'),(450,'3,000.00')],[(45,'09/11/2026'),(120,'CROMA ELECTRONICS'),(450,'24,990.00')],[(45,'15/11/2026'),(120,'SWIGGY'),(450,'116.15')]],
"""date|What is the statement date?|D:20-11-2026
date|When is the payment due?|D:08-12-2026
date|What is the due date?|D:08-12-2026
date|When did I shop at Croma?|D:09-11-2026
amount|How much do I owe?|N:32418.55
amount|What is the minimum payment?|N:1621
amount|What is my credit limit?|N:300000
amount|How much did I spend at Big Bazaar?|N:4312.40
name|Whose card is this?|ROHIT KHANNA
trap|What are the reward points?|-""")
d['salary-slip']=([[(150,'KAVERI TEXTILE MILLS PVT LTD',12,1)],[(160,'Payslip for the month of October 2026',10,1)],'---',[(45,'Emp Code : KTM0452'),(320,'Name : Suresh Babu M')],[(45,'Designation : Shift Supervisor'),(320,'Department : Weaving')],[(45,'DOJ : 17-Jan-2018'),(320,'PAN : AXKPB4417L')],[(45,'UAN : 100987654321'),(320,'Bank A/c : 30987654410')],[(45,'Days Payable : 31'),(320,'LOP Days : 0')],'---',[(45,'Earnings',9,1),(200,'Amount',9,1),(320,'Deductions',9,1),(470,'Amount',9,1)],[(45,'Basic'),(200,'19,500.00'),(320,'Provident Fund'),(470,'2,340.00')],[(45,'HRA'),(200,'7,800.00'),(320,'ESI'),(470,'0.00')],[(45,'Conveyance'),(200,'1,600.00'),(320,'Professional Tax'),(470,'200.00')],[(45,'Special Allowance'),(200,'4,250.00'),(320,'Advance'),(470,'1,500.00')],[(45,'Gross Earnings',9,1),(200,'33,150.00'),(320,'Total Deductions',9,1),(470,'4,040.00')],'---',[(45,'Net Pay : Rs. 29,110.00',10,1)],'(Rupees Twenty Nine Thousand One Hundred Ten Only)',None,'Credited on 31-Oct-2026'],
"""date|When did he join?|D:17-01-2018
date|What is the date of joining?|D:17-01-2018
date|When was the salary credited?|D:31-10-2026
date|Which month is this payslip for?|October 2026
amount|What is the net pay?|N:29110
amount|What is the gross salary?|N:33150
amount|How much is the HRA?|N:7800
amount|How much PF was deducted?|N:2340
name|What is the employee's name?|Suresh Babu
other|What is his designation?|Shift Supervisor
other|What is the PAN number?|AXKPB4417L
trap|What is the bonus?|-""")
d['loan-sanction']=([[(45,'JANASEVA COOPERATIVE BANK LTD.',12,1)],'Branch: Nashik Road',[(45,'Ref No. JCB/HL/4471/2026-27'),(400,'Dt. 09.09.2026')],None,'To','Shri Prakash Jadhav and Smt. Anita Jadhav',None,[(45,'Subject: Sanction of Housing Loan',10,1)],None,'We are pleased to inform that your application dated 21.08.2026 has been considered and a housing','loan is sanctioned on the following terms:',None,[(45,'Loan Amount'),(250,'Rs. 28,00,000/-')],[(45,'Rate of Interest'),(250,'8.65% p.a. (floating)')],[(45,'Tenure'),(250,'240 months')],[(45,'EMI'),(250,'Rs. 24,560/-')],[(45,'First EMI Date'),(250,'05.11.2026')],[(45,'Processing Fee'),(250,'Rs. 7,000/- + GST')],[(45,'Margin'),(250,'20%')],None,'This sanction is valid for 90 days from the date of this letter.'],
"""date|When was the loan sanctioned?|D:09-09-2026
date|What is the letter date?|D:09-09-2026
date|When is the first EMI?|D:05-11-2026
date|When did they apply for the loan?|D:21-08-2026
amount|How much loan was sanctioned?|N:2800000
amount|What is the EMI?|N:24560
other|What is the interest rate?|8.65
other|What is the loan tenure?|240 months||20 years
amount|What is the processing fee?|N:7000
name|Who are the borrowers?|Prakash&&Anita
trap|What is the prepayment penalty?|-""")
d['driving-licence']=([[(170,'INDIAN UNION DRIVING LICENCE',11,1)],[(200,'GOVERNMENT OF KERALA',9)],'---',[(45,'DL No. KL07 20150012345'),(330,'DOI: 12-05-2015')],[(45,'Name: SREEJITH V NAIR'),(330,'Blood Group: B+')],[(45,'S/D/W of: VIJAYAN NAIR'),(330,'DOB: 30-08-1991')],'Address: THEKKE HOUSE, EDAPPALLY, ERNAKULAM 682024',[(45,'Valid Till: 11-05-2035 (NT)'),(330,'COV: LMV, MCWG')]],
"""date|When does the licence expire?|D:11-05-2035
date|What is the date of birth?|D:30-08-1991
date|When was the licence issued?|D:12-05-2015
date|Until when is this licence valid?|D:11-05-2035
name|Who is the licence holder?|SREEJITH
other|What is the licence number?|20150012345
other|What is the blood group?|B+
trap|What is the phone number?|-""",'scan')
d['hall-ticket']=([[(140,'STATE ENGINEERING ENTRANCE TEST 2027',12,1)],[(240,'ADMIT CARD',10,1)],'---',[(45,'Roll Number'),(200,'2704118')],[(45,"Candidate's Name"),(200,'IRFAN SHEIKH')],[(45,"Father's Name"),(200,'ABDUL SHEIKH')],[(45,'Date of Birth'),(200,'14/01/2009')],[(45,'Category'),(200,'OBC-NCL')],'---',[(45,'Date of Examination'),(200,'Sunday, 9 May 2027')],[(45,'Reporting Time'),(200,'8:00 AM')],[(45,'Gate Closing Time'),(200,'9:15 AM')],[(45,'Exam Timing'),(200,'9:30 AM to 12:30 PM')],[(45,'Test Centre'),(200,'Govt. Polytechnic, Civil Lines, Nagpur')],None,'Results will be declared on 11 June 2027.'],
"""date|When is the exam?|D:09-05-2027
date|What is the exam date?|D:09-05-2027
date|What is the candidate's date of birth?|D:14-01-2009
date|When will the results come out?|D:11-06-2027
date|What time should I reach the centre?|8:00
other|Where is the exam centre?|Polytechnic
other|What is the roll number?|2704118
name|What is the candidate's name?|IRFAN
name|What is the father's name?|ABDUL""")
d['fd-receipt']=([[(45,'Vindhya Gramin Bank',13,1),(380,'TERM DEPOSIT ADVICE',10,1)],None,[(45,'Depositor: Smt. Kamala Devi Agrawal'),(380,'Date: 01-Apr-2025')],[(45,'Nominee: Rakesh Agrawal'),(380,'CIF: 80012347765')],'---',[(45,'Account No.',8.5,1),(140,'Principal (Rs)',8.5,1),(230,'Value Date',8.5,1),(310,'Period',8.5,1),(380,'Rate %',8.5,1),(430,'Maturity Date',8.5,1),(510,'Maturity Value',8.5,1)],[(45,'5520013398',8.5),(140,'2,00,000.00',8.5),(230,'01-Apr-2025',8.5),(310,'36 months',8.5),(380,'7.10',8.5),(430,'01-Apr-2028',8.5),(510,'2,47,012',8.5)]],
"""date|When does the FD mature?|D:01-04-2028
date|What is the maturity date?|D:01-04-2028
date|When was the deposit made?|D:01-04-2025
amount|How much was deposited?|N:200000
amount|How much will I get at maturity?|N:247012
other|What is the interest rate?|7.10||7.1
name|Who is the nominee?|Rakesh
name|Who is the depositor?|Kamala
trap|What is the TDS amount?|-""")
d['society-notice']=(['PEARL HEIGHTS CO-OPERATIVE HOUSING SOCIETY LTD.','Regn. No. BOM/HSG/7719 of 1994','','Date: 3rd Oct 2026','','NOTICE OF ANNUAL GENERAL BODY MEETING','','Notice is hereby given that the 32nd Annual General Body Meeting of the members will be held on','Sunday, the 25th October, 2026 at 10.30 a.m. in the society clubhouse.','','AGENDA','1. To confirm the minutes of the last AGM held on 28th September 2025.','2. To adopt the audited accounts for the year ended 31st March 2026.','3. To revise maintenance charges from Rs. 4,200 to Rs. 4,750 per month with effect from 1st January 2027.','','Members with dues must clear them by 20/10/2026 to be eligible to vote.','','For and on behalf of the Managing Committee','Sd/-','Joaquim Fernandes','Hon. Secretary'],
"""date|When is the meeting?|D:25-10-2026
date|What is the date of the notice?|D:03-10-2026
date|When was the last AGM?|D:28-09-2025
date|When will the new maintenance charges start?|D:01-01-2027
date|By when should members clear their dues?|D:20-10-2026
date|What time is the meeting?|10.30
amount|What is the new maintenance charge?|N:4750
other|Where will the meeting be held?|clubhouse
name|Who is the secretary?|Joaquim""",'txt')
write('india-dev',d)
