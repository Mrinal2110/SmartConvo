"""A second set of made-up Indian papers of further kinds, written after the engine was frozen again. First run counts."""
import sys; sys.path.insert(0,'/tmp/work/bench')
from mk import write
d={}
d['gas-refill']=([[(45,'BHARATI GAS AGENCY',13,1),(360,'CASH MEMO',11,1)],[(45,'LPG Distributor, Tonk Road, Jaipur',9)],'---',[(45,'Consumer No: 6104472'),(330,'Memo Date: 18-11-2026')],[(45,'Consumer: Kavita Meena'),(330,'Booking Date: 15-11-2026')],[(45,'Delivery Date: 19-11-2026'),(330,'Delivery Man: Ramlal')],'---',[(45,'14.2 kg domestic cylinder refill'),(450,'862.38')],[(45,'CGST 2.5%'),(450,'21.56')],[(45,'SGST 2.5%'),(450,'21.56')],[(45,'Net Amount',10,1),(450,'905.50',10,1)],None,'Next refill can be booked after 04-12-2026.'],
"""date|When was the cylinder delivered?|D:19-11-2026
date|When was the refill booked?|D:15-11-2026
date|When can I book the next refill?|D:04-12-2026
amount|How much did the refill cost in total?|N:905.50
name|Who is the consumer?|Kavita Meena
other|What is the consumer number?|6104472
trap|What is the subsidy amount?|-""")
d['bus-ticket']=([[(45,'SafarBus',15,1),(380,'Booking ID: SB88120473')],None,[(45,'Nagpur',12,1),(200,'to',10),(250,'Hyderabad',12,1)],[(45,'Travels: Orange Coach Lines, A/C Sleeper (2+1)')],None,[(45,'Boarding Point',9,1),(230,'Boarding Time',9,1),(400,'Seat',9,1)],[(45,'Sitabuldi, near Metro gate 2'),(230,'21:30, 14 Feb 2027'),(400,'L7')],None,[(45,'Dropping Point',9,1),(230,'Dropping Time',9,1),(400,'Travellers',9,1)],[(45,'Ameerpet'),(230,'06:45, 15 Feb 2027'),(400,'Sanjay Wankhede (M, 45)')],'---',[(45,'Ticket price'),(300,'Rs 1,150')],[(45,'Discount'),(300,'- Rs 100')],[(45,'Amount paid'),(300,'Rs 1,050')]],
"""date|What is the date of journey?|D:14-02-2027
date|What time does the bus leave?|21:30
date|When will I reach Hyderabad?|D:15-02-2027||06:45
amount|How much was paid?|N:1050
other|What is the seat number?|L7
other|Where do I board the bus?|Sitabuldi
other|What is the booking ID?|SB88120473
trap|What is the driver's phone number?|-""")
d['rent-receipt']=(['RENT RECEIPT','','Receipt No. 11                                   Dated: 02/11/2026','','Received with thanks from Shri Mohan Lal Verma the sum of Rs. 14,000/- (Rupees Fourteen','Thousand only) towards rent of the premises at 3rd Floor, B-88, Shakti Nagar, Delhi for the','month of October 2026, paid by UPI on 01/11/2026.','','','Landlord: Smt. Sudesh Kohli','PAN: ABCPK5521H'],
"""date|What is the date of the receipt?|D:02-11-2026
date|When was the rent paid?|D:01-11-2026
date|Which month's rent is this?|October 2026
amount|How much rent was paid?|N:14000
name|Who is the landlord?|Sudesh Kohli
name|Who paid the rent?|Mohan Lal
other|What is the PAN?|ABCPK5521H
trap|What is the electricity charge?|-""",'txt')
d['property-tax']=([[(130,'PURVANCHAL MUNICIPAL CORPORATION',12,1)],[(190,'PROPERTY TAX DEMAND NOTICE 2026-27',10,1)],'---',[(45,'Property ID'),(190,'07-114-0092-A'),(350,'Demand Date'),(460,'12/06/2026')],[(45,'Owner'),(190,'Imtiaz Alam'),(350,'Due Date'),(460,'30/09/2026')],[(45,'Built-up area'),(190,'1,240 sq ft'),(350,'Usage'),(460,'Residential')],'---',[(45,'General tax'),(460,'3,410.00')],[(45,'Education cess'),(460,'341.00')],[(45,'Arrears up to 31/03/2026'),(460,'1,205.00')],[(45,'Total Demand',10,1),(460,'4,956.00',10,1)],None,'A rebate of 5% is allowed on current demand if the full amount is paid by 31/07/2026.','Interest at 1.5% per month applies after the due date.'],
"""date|When was this notice issued?|D:12-06-2026
date|By when should the tax be paid?|D:30-09-2026
date|Till when can I get the rebate?|D:31-07-2026
amount|What is the total tax to be paid?|N:4956
amount|How much are the arrears?|N:1205
name|Who is the property owner?|Imtiaz Alam
other|What is the property ID?|07-114-0092-A
trap|What is the water tax?|-""")
d['appointment-doc']=([[(45,'LOTUS EYE CARE CENTRE',13,1)],'Sector 9, Chandigarh','---',[(45,'APPOINTMENT SLIP',11,1)],[(45,'Token No : 23'),(300,'UHID : LE-77120')],[(45,'Patient Name : Harpreet Kaur'),(300,'Age / Sex : 52 / F')],[(45,'Doctor : Dr. Neelam Sood'),(300,'Department : Retina')],[(45,'Appointment Date : 08/01/2027'),(300,'Slot : 11:15 AM')],[(45,'Booked On : 20/12/2026'),(300,'Fee Paid : Rs. 700')],'---','Please arrive 20 minutes early and bring your old reports.'],
"""date|When is the appointment?|D:08-01-2027
date|When was the appointment booked?|D:20-12-2026
date|What time is the appointment?|11:15
amount|What was the consultation fee?|N:700
name|Which doctor is it with?|Neelam Sood
name|Who is the patient?|Harpreet
other|What is the token number?|23
other|Which department?|Retina
trap|What is the room number?|-""",'scan')
d['noc']=([[(45,'SARVODAY FINANCE LIMITED',13,1)],'Regd. Office: Ashram Road, Ahmedabad 380009',None,[(45,'Ref: SFL/NOC/90331'),(380,'5th December, 2026')],None,'To,','Mr. Bhavesh Solanki','Maninagar, Ahmedabad',None,[(45,'Sub: No Objection Certificate for Loan A/c No. TW-5567120',10,1)],None,'Dear Sir,',None,'This is to confirm that the two-wheeler loan of Rs. 78,000 availed by you on 12th June, 2024 has','been fully repaid and the account was closed on 28th November, 2026. There are no dues','outstanding against the said loan as on date.',None,'We have no objection to removal of our hypothecation on vehicle GJ 01 VK 6620. This certificate','is valid for 90 days from the date of issue.',None,'For Sarvoday Finance Limited',None,'Ketan Trivedi','Authorised Signatory'],
"""date|When was this NOC issued?|D:05-12-2026
date|When was the loan closed?|D:28-11-2026
date|When was the loan taken?|D:12-06-2024
date|Until when is the certificate valid?|D:05-03-2027||D:04-03-2027
amount|How much was the loan amount?|N:78000
name|Which company issued it?|Sarvoday
name|Who signed it?|Ketan Trivedi
other|What is the loan account number?|TW-5567120
trap|What is the interest rate?|-""")
d['salary-letter']=([[(45,'VEDANT AUTO COMPONENTS LTD.',12,1)],None,[(45,'Private & Confidential')],[(45,'Date: April 10, 2026')],None,'Ms. Lakshmi Prabha','Employee Code 40876',None,[(45,'Subject: Salary Revision',10,1)],None,'Dear Lakshmi,',None,'In recognition of your performance during 2025-26, your gross salary is revised to Rs. 68,500 per','month with effect from 1 April 2026. Your next review will be in April 2027.',None,'All other terms of your appointment dated 3 August 2021 remain unchanged.',None,'Yours sincerely,',None,'Sunil Bhargava','Vice President - Human Resources'],
"""date|What is the date of this letter?|D:10-04-2026
date|From when does the new salary apply?|D:01-04-2026
date|When was the appointment letter dated?|D:03-08-2021
amount|What is the revised salary?|N:68500
name|Who signed the letter?|Sunil Bhargava
name|Who is the employee?|Lakshmi Prabha
other|What is the employee code?|40876
trap|What is the bonus amount?|-""")
d['courier']=([[(45,'QuickShip Couriers',14,1),(380,'AWB 7730 1184 552')],'---',[(45,'From',9,1),(310,'To',9,1)],[(45,'Meera Handicrafts, Kutch'),(310,'Arjun Bhatia, Gurugram 122002')],'---',[(45,'Pickup date',9,1),(170,'Expected delivery',9,1),(310,'Weight',9,1),(430,'Freight',9,1)],[(45,'09 Dec 2026'),(170,'13 Dec 2026'),(310,'2.4 kg'),(430,'Rs. 310')],None,[(45,'Contents: Embroidered bags'),(310,'Declared value: Rs. 4,500')]],
"""date|When will the parcel be delivered?|D:13-12-2026
date|When was it picked up?|D:09-12-2026
amount|What is the declared value?|N:4500
amount|How much is the freight?|N:310
other|What is the weight?|2.4
other|What is inside the parcel?|Embroidered bags
name|Who sent it?|Meera
trap|What is the insurance charge?|-""")
d['warranty']=([[(180,'WARRANTY CARD',14,1)],'---',[(45,'Product'),(200,': FrostKing Refrigerator 265 L')],[(45,'Model No.'),(200,': FK-265DX')],[(45,'Serial No.'),(200,': 2609FK118834')],[(45,'Date of Purchase'),(200,': 22 / 10 / 2026')],[(45,'Invoice No.'),(200,': RE/5521')],[(45,"Customer's Name"),(200,': Thomas Kurian')],[(45,'Dealer'),(200,': Royal Electronics, Kottayam')],'---','Warranty: 1 year on the product and 10 years on the compressor from the date of purchase.','Warranty is void if the serial number is removed.'],
"""date|When was the fridge bought?|D:22-10-2026
date|When does the product warranty end?|D:21-10-2027||D:22-10-2027
name|What is the customer's name?|Thomas Kurian
name|Who is the dealer?|Royal Electronics
other|What is the model number?|FK-265DX
other|What is the serial number?|2609FK118834
other|How long is the compressor warranty?|10 years
trap|What was the price?|-""")
d['mutual-fund']=([[(45,'Pragati Mutual Fund',13,1),(360,'Transaction Confirmation',10,1)],None,[(45,'Folio No.'),(170,'9912047/33'),(330,'Investor'),(430,'Smita Joglekar')],[(45,'Scheme'),(170,'Pragati Index Fund'),(330,'Mode'),(430,'SIP')],None,[(45,'Transaction Date',9,1),(160,'NAV Date',9,1),(250,'Amount (Rs)',9,1),(350,'NAV',9,1),(430,'Units',9,1)],[(45,'07-Dec-2026'),(160,'08-Dec-2026'),(250,'5,000.00'),(350,'43.2160'),(430,'115.698')],None,'Your next SIP instalment is due on 07-Jan-2027.','SIP registered from 07-Mar-2025 to 07-Feb-2030.'],
"""date|What is the transaction date?|D:07-12-2026
date|When is the next SIP due?|D:07-01-2027
date|When does the SIP end?|D:07-02-2030
amount|How much was invested?|N:5000
other|What is the NAV?|43.2160||43.216
other|How many units did I get?|115.698
other|What is the folio number?|9912047/33
name|Who is the investor?|Smita
trap|What is the exit load?|-""")
d['marksheet']=([[(120,'BOARD OF SCHOOL EDUCATION, MALWA REGION',12,1)],[(190,'SECONDARY SCHOOL EXAMINATION 2026',10,1)],[(230,'STATEMENT OF MARKS',10,1)],'---',[(45,'Roll No. 5520178'),(320,'School Code 20418')],[(45,'Name : ROHAN PATIDAR')],[(45,"Mother's Name : SEEMA PATIDAR")],[(45,'Date of Birth : 05/06/2010')],'---',[(45,'Subject',9,1),(230,'Max',9,1),(320,'Obtained',9,1),(430,'Grade',9,1)],[(45,'HINDI'),(230,'100'),(320,'81'),(430,'A2')],[(45,'ENGLISH'),(230,'100'),(320,'74'),(430,'B1')],[(45,'MATHEMATICS'),(230,'100'),(320,'93'),(430,'A1')],[(45,'SCIENCE'),(230,'100'),(320,'88'),(430,'A2')],[(45,'TOTAL',9,1),(230,'400',9,1),(320,'336',9,1)],'---',[(45,'Result : PASS'),(320,'Date of Issue : 14/05/2026')]],
"""date|What is the date of birth?|D:05-06-2010
date|When was the marksheet issued?|D:14-05-2026
other|How many marks in mathematics?|93
other|What is the roll number?|5520178
other|What is the result?|PASS
name|What is the student's name?|ROHAN
name|What is the mother's name?|SEEMA
trap|What is the attendance?|-""",'scan')
d['meeting-letter']=([[(45,'Gyan Deep Public School',13,1)],'Boring Road, Patna 800001',None,[(400,'16.01.2027')],None,'Dear Parents,',None,'The Parent Teacher Meeting for Classes VI to VIII will be held on Saturday, 23.01.2027 from','9:00 a.m. to 12:30 p.m. in the respective classrooms.',None,'The Annual Sports Day is scheduled for 06.02.2027 at the school ground. Kindly submit the','consent form by 28.01.2027.',None,'The school will remain closed on 26.01.2027 on account of Republic Day.',None,'Warm regards,',None,'Mrs. Anjana Sinha','Principal'],
"""date|When is the parent teacher meeting?|D:23-01-2027
date|When is sports day?|D:06-02-2027
date|What is the last date to submit the consent form?|D:28-01-2027
date|What is the date of the letter?|D:16-01-2027
date|On which day is the school closed?|D:26-01-2027
name|Who is the principal?|Anjana Sinha
name|Which school sent this?|Gyan Deep
trap|What is the bus fee?|-""")
write('india-held2',d)
