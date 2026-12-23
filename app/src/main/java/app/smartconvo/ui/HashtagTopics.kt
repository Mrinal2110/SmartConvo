package app.smartconvo.ui

/**
 * Every hashtag dore offers, in the 12 categories a person sees on the hashtag page and when picking the first ones
 * (round 4 design, 23 Dec). The server's own lists say which hashtags exist; this only sorts them.
 */
internal val HASHTAG_TOPICS: List<Pair<String, List<String>>> = listOf(
    "Stories & books" to (
        "stories|poems|books|comics|articles|short stories|novels|novellas|flash fiction|micro fiction|fan fiction|essays|letters|diaries|" +
        "journals|memoirs|autobiographies|biographies|reviews|book reviews|film reviews|opinions|magazines|zines|pamphlets|booklets|scripts|" +
        "screenplays|stage plays|monologues|storyboards|lyrics|haiku|shayari|ghazals|limericks|quotes|proverbs|book summaries|comic strips|manga|" +
        "graphic novels|book covers|bookbinding|creative writing|storytelling|journalism|news writing|fiction|non fiction|fantasy|science fiction|" +
        "adventure|romance|love stories|comedy|drama|satire|historical fiction|mythology|ramayana|mahabharata|panchatantra|fables|fairy tales|" +
        "folk tales|legends|bedtime stories|childrens stories|young adult|coming of age|school stories|college life|slice of life|family stories|" +
        "friendship|travel stories|animal stories|time travel|superheroes|detective stories|spy stories|magical realism|inspiring stories|" +
        "true stories|moral stories|writing prompts|worldbuilding|characters|writing tips|self publishing|editing|proofreading|reading lists|" +
        "book clubs|libraries|classics|literature|indian literature|shakespeare|tagore|premchand|love poems|nature poems|childrens poems|free verse|" +
        "sonnets|songs|hymns|blogging"
    ),
    "Art & design" to (
        "art|drawings|paintings|printables|animations|designs|invitations|greeting cards|postcards|bookmarks|stickers|infographics|blueprints|" +
        "sketches|sketchbooks|doodles|portraits|caricatures|cartoons|character design|concept art|digital art|pixel art|vector art|line art|" +
        "ink drawings|pencil drawings|charcoal|watercolour|oil painting|murals|street art|graffiti|abstract art|realism|minimalism|pop art|" +
        "folk art|madhubani|warli|gond art|pattachitra|kalamkari|miniature painting|mandalas|calligraphy|hand lettering|typography|fonts|logos|" +
        "posters|illustrations|botanical art|animal art|landscape art|still life|figure drawing|colour theory|colouring pages|collage|printmaking|" +
        "stencils|tattoo design|sculpture|clay modelling|ceramics|pottery|mosaics|paper art|paper cutting|scrapbooks|graphic design|web design|" +
        "app design|icons|wireframes|branding|packaging|fashion design|sewing|sewing patterns|embroidery|knitting|crochet|weaving|block printing|" +
        "tie dye|jewellery|beadwork|leather craft|woodworking|carpentry|crafts|architecture|floor plans|landscaping|model making|miniatures|masks|" +
        "costumes|banners|product design"
    ),
    "Tech" to (
        "mini tools|web pages|code|python|technology|ai|claude|openai|electronics projects|circuits|javascript|typescript|java|kotlin|swift|" +
        "rust|golang|php|ruby|css|sql|bash|scratch coding|web development|app development|android|game development|databases|algorithms|" +
        "data structures|machine learning|deep learning|data science|data analysis|data visualisation|cloud computing|cybersecurity|networking|linux|" +
        "open source|automation|chatbots|browser extensions|debugging|code snippets|coding for beginners|coding challenges|computer science|" +
        "operating systems|computer basics|spreadsheets|excel|powerpoint|calculators|dashboards|simulations|landing pages|portfolios|robotics|" +
        "drones|sensors|arduino|raspberry pi|internet of things|virtual reality|augmented reality|blockchain|quantum computing|prompts|" +
        "prompt engineering|gemini|digital skills|typing|online safety|privacy"
    ),
    "Science & maths" to (
        "science|maths|experiments|lab reports|charts|diagrams|physics|chemistry|biology|botany|zoology|ecology|genetics|evolution|microbiology|" +
        "biotechnology|biochemistry|anatomy|physiology|neuroscience|psychology|astronomy|astrophysics|space|planets|moon|mars missions|rockets|" +
        "satellites|isro|nasa|telescopes|relativity|quantum physics|thermodynamics|optics|electricity|magnetism|atoms|molecules|periodic table|" +
        "organic chemistry|chemical reactions|nanotechnology|geology|minerals|fossils|dinosaurs|earthquakes|volcanoes|meteorology|photosynthesis|" +
        "dna|viruses|bacteria|fungi|human body|heart|immunity|vaccines|scientists|inventions|discoveries|science projects|science experiments|" +
        "science facts|arithmetic|algebra|geometry|trigonometry|calculus|statistics|probability|number theory|linear algebra|matrices|vectors|" +
        "equations|sequences|logic|proofs|fractions|percentages|ratios|multiplication tables|mental maths|vedic maths|maths tricks|maths puzzles|" +
        "maths formulas|coordinate geometry|differential equations|mathematicians"
    ),
    "Study" to (
        "guides|study notes|languages|education|exams|research papers|presentations|speeches|debates|quizzes|worksheets|flashcards|cheat sheets|" +
        "certificates|glossaries|dictionaries|manuals|tutorials|how to|tips|solved papers|question banks|summaries|mind maps|maps|timelines|" +
        "class notes|lecture notes|homework|syllabus|textbooks|lesson plans|teaching|teachers|classroom|school|primary school|high school|college|" +
        "university|preschool|kindergarten|homeschooling|online learning|self study|study tips|study plans|memory techniques|academic writing|" +
        "essay writing|letter writing|handwriting|spelling|phonics|reading practice|public speaking|scholarships|admissions|study abroad|class six|" +
        "class seven|class eight|class nine|class ten|class eleven|class twelve|ncert|cbse|icse|state board|board exams|entrance exams|neet|jee|" +
        "upsc|ssc|clat|bank exams|railway exams|police exams|teaching exams|defence exams|ielts|toefl|gre|previous papers|mock tests|" +
        "sample papers|general knowledge|current affairs|reasoning|aptitude|special education|adult education|literacy|montessori|educational games|" +
        "english|hindi|telugu|tamil|kannada|malayalam|marathi|bengali|gujarati|punjabi|odia|assamese|urdu|sanskrit|konkani|nepali|arabic|" +
        "persian|turkish|french|german|spanish|portuguese|italian|russian|chinese|japanese|korean|latin|greek|sign language|grammar|vocabulary|" +
        "pronunciation|idioms|translation|spoken english|linguistics|etymology|slang|mother tongue|student life|hostel life"
    ),
    "History & society" to (
        "history|interviews|ancient history|medieval history|modern history|world history|indian history|indus valley|mauryan empire|gupta empire|" +
        "chola dynasty|vijayanagara|mughal empire|maratha empire|british india|freedom fighters|independence|gandhi|ambedkar|ancient egypt|" +
        "ancient rome|ancient greece|renaissance|industrial revolution|silk road|archaeology|local history|family history|genealogy|oral history|" +
        "women in history|geography|capitals|villages|civics|constitution|democracy|elections|politics|government|law|human rights|consumer rights|" +
        "right to information|economics|sociology|anthropology|philosophy|ethics|social work|volunteering|women|gender|disability|childhood|youth|" +
        "rural life"
    ),
    "Money & work" to (
        "templates|money|business|jobs|newsletters|case studies|checklists|planners|calendars|trackers|internships|startups|small business|" +
        "home business|freelancing|remote work|entrepreneurship|business plans|business ideas|pitch decks|marketing|digital marketing|social media|" +
        "content writing|copywriting|email writing|advertising|sales|negotiation|customer service|retail|e commerce|exports|supply chain|logistics|" +
        "manufacturing|project management|product management|management|leadership|teamwork|human resources|productivity|time management|goal setting|" +
        "market research|accounting|bookkeeping|invoices|contracts|legal templates|proposals|resumes|cover letters|job interviews|career advice|" +
        "job search|soft skills|communication skills|nonprofits|restaurants|tailoring|budgeting|saving|investing|stock market|mutual funds|gold|" +
        "real estate|banking|loans|credit cards|insurance|taxes|income tax|gst|pensions|retirement|financial planning|financial literacy|" +
        "personal finance|inflation|cryptocurrency|upi|fraud awareness|government schemes|frugal living|application letters|official letters|" +
        "complaint letters"
    ),
    "Health & family" to (
        "health|fitness|exercise|home workouts|gym|strength training|stretching|yoga|meditation|breathing exercises|mindfulness|sleep|nutrition|" +
        "healthy eating|diet plans|weight loss|diabetes care|heart health|first aid|home remedies|ayurveda|homeopathy|medicine|nursing|pharmacy|" +
        "dentistry|physiotherapy|hygiene|womens health|pregnancy|baby care|child health|elder care|skin care|hair care|allergies|asthma|back pain|" +
        "mental wellbeing|stress relief|self care|habits|motivation|confidence|gratitude|happiness|self improvement|relationships|parenting|" +
        "fatherhood|motherhood|family|marriage|friends|kindness|road safety|emergency planning|kids activities|baby names|family trees|life lessons|" +
        "bucket lists|resolutions|habits"
    ),
    "Food & home" to (
        "recipes|furniture|diy|upcycling|repair|home repair|interior design|home decor|candles|soap making|gift ideas|party ideas|cooking|baking|" +
        "cakes|bread|cookies|desserts|sweets|snacks|breakfast|lunch boxes|soups|salads|sandwiches|curries|rice dishes|biryani|dal|dosa|idli|" +
        "chutneys|pickles|spices|street food|vegetarian|vegan|chicken|seafood|millets|drinks|tea|coffee|smoothies|ice cream|chocolate|" +
        "festival food|south indian food|north indian food|chinese food|italian food|mexican food|japanese food|thai food|quick recipes|" +
        "low cost meals|meal plans|kitchen tips|food science|food history|recipe books|cooking for beginners|home organisation|cleaning|laundry|" +
        "daily routines|minimalist living|home buying|cars|motorbikes|driving"
    ),
    "Nature & farming" to (
        "farming|nature|oceans|weather|climate change|animals|birds|insects|reptiles|mammals|rivers|mountains|deserts|islands|agriculture|" +
        "organic farming|crops|rice farming|wheat|cotton|sugarcane|vegetables|fruits|mangoes|flowers|horticulture|hydroponics|terrace gardens|" +
        "kitchen gardens|houseplants|gardening tips|seeds|soil|compost|irrigation|water saving|pest control|dairy|poultry|fish farming|beekeeping|" +
        "mushroom farming|veterinary care|forests|trees|wildlife|tigers|elephants|butterflies|birdwatching|national parks|conservation|biodiversity|" +
        "endangered animals|environment|sustainability|recycling|waste management|pollution|clean energy|solar power|wind power|beaches|monsoon|" +
        "pets|dogs|cats|pet care|aquariums"
    ),
    "Travel & culture" to (
        "travel|culture|rangoli|kolam|mehndi|monuments|forts|temples|palaces|museums|heritage|travel guides|itineraries|road trips|train travel|" +
        "budget travel|solo travel|backpacking|camping|hiking|trekking|pilgrimage|city guides|travel tips|packing lists|india|andhra pradesh|" +
        "telangana|tamil nadu|karnataka|kerala|maharashtra|goa|gujarat|rajasthan|punjab|delhi|uttar pradesh|bihar|west bengal|odisha|assam|" +
        "kashmir|uttarakhand|northeast india|himalayas|hyderabad|bengaluru|chennai|mumbai|kolkata|jaipur|varanasi|africa|europe|australia|" +
        "festivals|diwali|holi|sankranti|pongal|ugadi|onam|eid|christmas|navratri|durga puja|ganesh chaturthi|raksha bandhan|new year|birthdays|" +
        "weddings|traditions|sarees|hinduism|islam|christianity|sikhism|buddhism|jainism|spirituality|bhagavad gita|vedas|prayers|astrology|" +
        "etiquette"
    ),
    "Fun" to (
        "games|sports|riddles|jokes|puns|puzzles|crosswords|sudoku|origami|toys|soft toys|puppets|browser games|card games|board games|" +
        "word games|maths games|memory games|role playing games|strategy games|chess|cricket|football|hockey|kabaddi|badminton|tennis|table tennis|" +
        "volleyball|basketball|swimming|athletics|running|marathons|cycling|wrestling|boxing|martial arts|karate|judo|gymnastics|archery|golf|" +
        "skating|motorsport|olympics|world cup|sports training|carrom|indoor games|outdoor games|traditional games|video games|game guides|esports|" +
        "music|music theory|sheet music|guitar|guitar chords|piano|violin|flute|tabla|veena|sitar|drums|singing|carnatic music|hindustani music|" +
        "folk music|devotional songs|rap|songwriting|dance|bharatanatyam|folk dance|theatre|acting|film making|cinema|documentaries|stop motion|" +
        "photography tips|radio|magic tricks|stand up comedy|hobbies|collecting|coins|stamp collecting"
    ),
).map { (name, tags) -> name to tags.split('|') }

/** The categories without what an admin hid. */
internal fun hashtagTopics(): List<Pair<String, List<String>>> = HASHTAG_TOPICS.map { (n, l) -> n to l.filter(Keywords::offered) }.filter { it.second.isNotEmpty() }
