"""A fourth set of made-up Indian papers of further kinds, written after the engine was frozen at 61d6aec. First run counts."""
import sys; sys.path.insert(0,'/tmp/work/bench')
from mk import write
d={}
d['landline']=([[(45,'Bharat Tele Services',13,1),(360,'TELEPHONE BILL',11,1)],[(45,'Mr. Anand Kulkarni'),(360,'Bill No: TB-55190267')],[(45,'14, Tilak Nagar, Nashik'),(360,'Bill Date: 04/12/2026')],[(45,'Phone: 0253-2314455'),(360,'Pay By: 24/12/2026')],'---',[(45,'Rental 01/11/2026 to 30/11/2026'),(460,'499.00')],[(45,'Call charges'),(460,'37.20')],[(45,'GST 18%'),(460,'96.52')],[(45,'Previous balance'),(460,'0.00')],'---',[(45,'Amount payable',10,1),(460,'632.72',10,1)],[(45,'After due date',9.5),(460,'682.72')],None,'Last payment of Rs. 588.82 received on 16/11/2026. Thank you.'],
"""date|When is the bill due?|D:24-12-2026
date|What is the bill date?|D:04-12-2026
date|When was the last payment received?|D:16-11-2026
amount|How much do I have to pay?|N:632.72
amount|What are the call charges?|N:37.20
name|Whose bill is this?|Anand Kulkarni
other|What is the bill number?|TB-55190267
trap|What is the customer's email?|-""")
d['blood-donor']=([[(170,'JEEVAN BLOOD CENTRE',13,1)],[(180,'DONOR CERTIFICATE',11,1)],None,'This is to certify that Mr. Imran Pasha, aged 31 years, donated one unit of blood','at our centre on 26 September 2026.',None,[(45,'Blood Group'),(180,'O Positive')],[(45,'Donor ID'),(180,'JBC-14420')],[(45,'Next eligible date'),(180,'25 December 2026')],None,None,[(380,'Dr. Lavanya Shetty')],[(380,'Medical Officer')]],
"""date|When was the blood donated?|D:26-09-2026
date|When can he donate again?|D:25-12-2026
other|What is the blood group?|O Positive
name|Who is the donor?|Imran Pasha
other|What is the donor ID?|JBC-14420
name|Who signed the certificate?|Lavanya
trap|What is the haemoglobin level?|-""")
d['scooter-quote']=([[(45,'GREENVOLT E-SCOOTERS',14,1)],[(45,'Authorised dealer: Mehta Auto, Ring Road, Surat')],'---',[(45,'QUOTATION',11,1)],[(45,'Quotation No.'),(160,'MA/Q/0762'),(330,'Date'),(420,'09-12-2026')],[(45,'Customer'),(160,'Falguni Parekh'),(330,'Valid till'),(420,'31-12-2026')],[(45,'Model'),(160,'Volt S1'),(330,'Colour'),(420,'Teal')],'---',[(45,'Ex-showroom price'),(430,'1,18,500')],[(45,'Registration & road tax'),(430,'6,240')],[(45,'Insurance (1+5 years)'),(430,'7,860')],[(45,'Less: subsidy'),(430,'-10,000')],[(45,'On-road price',10,1),(430,'1,22,600',10,1)],None,'Delivery within 3 weeks of booking. Booking amount Rs. 5,000.'],
"""date|Till when is the quotation valid?|D:31-12-2026
date|What is the quotation date?|D:09-12-2026
amount|What is the on-road price?|N:122600
amount|How much is the insurance?|N:7860
amount|What is the booking amount?|N:5000
name|Who is the customer?|Falguni
other|Which colour?|Teal
other|How long will delivery take?|3 weeks
trap|What is the battery warranty?|-""")
d['ration']=([[(130,'FOOD & CIVIL SUPPLIES DEPARTMENT',12,1)],[(190,'RATION CARD',11,1)],'---',[(45,'Card No : 2719 0043 5581'),(330,'Category : PHH')],[(45,'Head of Family : GEETA BAI SAHU'),(330,'Issue Date : 03.02.2022')],[(45,'Fair Price Shop : 114, Kotra'),(330,'Renewal Due : 02.02.2027')],'---',[(45,'S.No',9,1),(100,'Member Name',9,1),(270,'Relation',9,1),(380,'Date of Birth',9,1)],[(45,'1'),(100,'GEETA BAI SAHU'),(270,'Self'),(380,'12.08.1971')],[(45,'2'),(100,'RAMESH SAHU'),(270,'Husband'),(380,'05.03.1966')],[(45,'3'),(100,'POOJA SAHU'),(270,'Daughter'),(380,'21.11.2001')]],
"""date|When does the ration card need renewal?|D:02-02-2027
date|When was the ration card issued?|D:03-02-2022
date|What is Pooja's date of birth?|D:21-11-2001
name|Who is the head of the family?|GEETA
other|What is the card number?|2719 0043 5581
other|What category is the card?|PHH
trap|What is the family income?|-""",'scan')
d['camp-notice']=(['GRAM PANCHAYAT KHEDI','Tehsil Sausar, Dist. Chhindwara','','PUBLIC NOTICE                                         Dated 15/12/2026','','All residents are informed that a free eye check-up camp will be organised at the Panchayat Bhavan','on Sunday, 10 January 2027 from 9 am to 2 pm. Spectacles will be given free to senior citizens.','Names must be registered with the Panchayat Secretary by 5 January 2027.','','Contact: Shri Mangal Uikey, 70001 22984','','Sarpanch','Smt. Durga Dhurve'],
"""date|When is the eye camp?|D:10-01-2027
date|What is the last date to register?|D:05-01-2027
date|What is the date of the notice?|D:15-12-2026
date|What time does the camp start?|9 am
other|Where will the camp be held?|Panchayat Bhavan
name|Who is the contact person?|Mangal Uikey
trap|What is the entry fee?|-""",'txt')
d['pf-statement']=([[(45,'EMPLOYEE PROVIDENT FUND STATEMENT',12,1),(420,'2025-26',10,1)],'---',[(45,'Member Name'),(190,'KARTHIK SUBRAMANIAN'),(360,'UAN'),(430,'100482217730')],[(45,'Establishment'),(190,'Zenflow Systems'),(360,'Member ID'),(430,'TNMAS00417')],[(45,'Date of Joining'),(190,'11/06/2019'),(360,'Printed On'),(430,'02/07/2026')],'---',[(45,'Particulars',9,1),(250,'Employee (Rs)',9,1),(350,'Employer (Rs)',9,1),(450,'Pension (Rs)',9,1)],[(45,'Opening balance'),(250,'2,41,300'),(350,'1,12,850'),(450,'78,400')],[(45,'Contribution for the year'),(250,'43,200'),(350,'28,206'),(450,'14,994')],[(45,'Interest'),(250,'21,120'),(350,'10,340'),(450,'0')],[(45,'Closing balance',9.5,1),(250,'3,05,620',9.5,1),(350,'1,51,396',9.5,1),(450,'93,394',9.5,1)]],
"""date|When did he join?|D:11-06-2019
date|When was this statement printed?|D:02-07-2026
other|What is the UAN?|100482217730
name|Who is the member?|KARTHIK
name|What is the establishment name?|Zenflow
amount|What is the employee closing balance?|N:305620
trap|What is the nominee's name?|-""")
d['movie']=([[(45,'ORBIT CINEMAS',14,1)],'Phoenix Arcade, Lucknow',None,[(45,'Rang Barse (UA) Hindi',11,1)],[(45,'Sat, 19 Dec 2026'),(230,'06:45 PM')],[(45,'Screen 3'),(230,'Seats H11, H12')],'---',[(45,'Tickets 2 x 240.00'),(300,'480.00')],[(45,'Convenience fee'),(300,'56.64')],[(45,'Total',10,1),(300,'Rs. 536.64',10,1)],None,'Booking ID WZX8841   Booked on 17 Dec 2026'],
"""date|When is the show?|D:19-12-2026
date|What time is the movie?|06:45||6:45
date|When were the tickets booked?|D:17-12-2026
amount|How much did I pay in total?|N:536.64
other|What are the seat numbers?|H11
other|Which screen?|3
trap|What is the parking charge?|-""")
d['demand-letter']=([[(45,'ASHIANA HEIGHTS DEVELOPERS LLP',12,1)],'Kharadi, Pune',None,[(45,'Ref: AH/DL/2207'),(400,'Date: 01.12.2026')],None,'Mrs. Neelima Saxena','Flat B-1204',None,'Sub: Payment demand on completion of 9th slab',None,'Dear Madam,','We are pleased to inform you that the 9th slab of Tower B was completed on 24.11.2026. As per the','payment schedule, an instalment of Rs. 6,75,000 plus GST of Rs. 33,750 is now payable. Kindly remit','Rs. 7,08,750 on or before 16.12.2026. Interest at 10% p.a. will be charged on delayed payments.',None,'For Ashiana Heights Developers LLP',None,'Rohit Bansal','Accounts Manager'],
"""date|When was the 9th slab completed?|D:24-11-2026
date|What is the last date for payment?|D:16-12-2026
date|What is the date of this letter?|D:01-12-2026
amount|How much GST is payable?|N:33750
amount|What is the instalment amount?|N:675000
name|Who is the letter addressed to?|Neelima
name|Who signed it?|Rohit Bansal
other|What is the flat number?|1204
trap|What is the bank account number?|-""",'scan')
d['fuel']=(['      SHREE GANESH FUELS','   NH-44, Dharmapuri - 636705','','RCPT NO : 88217     NOZZLE: 04','DATE: 06/12/26      TIME: 08:14','VEH NO: TN29 AK 6021','PRODUCT: DIESEL','RATE/LTR : 92.44','VOLUME   : 21.64 L','AMOUNT   : Rs 2000.40','','THANK YOU VISIT AGAIN'],
"""date|When was the fuel filled?|D:06-12-2026
date|At what time was it filled?|08:14
amount|What was the amount?|N:2000.40
other|How many litres?|21.64
other|What is the vehicle number?|TN29 AK 6021
name|Which petrol pump is it?|GANESH
trap|What is the driver's name?|-""",'txt')
d['caste-cert']=([[(150,'OFFICE OF THE TAHSILDAR, WANI',12,1)],[(190,'INCOME CERTIFICATE',11,1)],[(45,'Certificate No. INC/2026/77410'),(400,'Date: 08/08/2026')],None,'This is to certify that Shri Vithal Namdeo Gedam, resident of Village Rajur, Taluka Wani,','District Yavatmal, has an annual family income of Rs. 96,000 (Rupees Ninety Six Thousand only)','from all sources for the year 2025-26.',None,'This certificate is valid up to 31/03/2027 and is issued for scholarship purpose.',None,[(400,'Tahsildar, Wani')]],
"""date|When was the certificate issued?|D:08-08-2026
date|Until when is the certificate valid?|D:31-03-2027
amount|What is the annual income?|N:96000
name|Who is the certificate for?|Vithal
other|What is the certificate number?|INC/2026/77410
other|What is it issued for?|scholarship
other|Which village is he from?|Rajur
trap|What is the Aadhaar number?|-""")
write('india-held4',d)
