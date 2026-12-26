

-- Fiction:
-- Fantasy, Science Fiction, Action&Adventure, Crime, Horror, Thriller, Historical Fiction, Romance
-- GraphicNovel, ShortStory, YoungAdult, NewAdult, Cildren,  (Dystopian, LGBTQ, Women's Fiction)
-- Non-fiction:
-- Biography, Food&Drink, Photography, SelfHelp, History, Travel, TrueCrime, Humor, Essays, Guide, Religion,
-- Humanities, Parenting, Science, 

CREATE TYPE book_genre AS ENUM ('ACTION', 'BIOGRAPHY', 'CHILDREN', 'CRIME', 'ESSAY', 'FANTASY',
'FOODDRINK', 'GRAPHICNOVEL', 'GUIDE', 'HISTORICALFICTION', 'HISTORY', 'HORROR' ,'HUMANITIES',
'HUMOR', 'IT', 'NEWADULT', 'PARENTING', 'PHILOSOPHICFICTION', 'PHOTOGRAPHY', 'RELIGION', 'ROMANCE',
'SCIENCE', 'SCIFI', 'SELFHELP', 'SHORTSTORY', 'THRILLER', 'TRAVEL', 'TRUECRIME', 'YOUNGADULT');

CREATE TYPE book_type AS ENUM ('FICTION', 'NONFICTION');

CREATE TYPE source_type AS ENUM ('BOOK', 'COURSE', 'LECTURE', 'TUTORIAL', 'YOUTUBE');
CREATE TYPE status_type AS ENUM('PLANNED', 'IN_PROGRESS', 'COMPLETED');
CREATE TYPE academic_activity_type AS ENUM ('LECTURE', 'PREPARATION', 'LEARNING', 'HOMEWORK', 'LAB', 'PROJECT', 'PRESENTATION');

CREATE TYPE human_category AS ENUM (
    'PARTNER',
    'EX_PARTNER',
    'FAMILY',
    'RELATIVE',
    'FRIEND',
    'FORMER_FRIEND',
    'FRIEND_OF_FRIEND',
    'ACQUAINTANCE',
    'NEIGHBOR',
    'COLLEAGUE',
    'BUSINESS_CONTACT',
    'CLASSMATE',
    'TEACHER',
    'LECTURER',
    'CLUB_MEMBER',
    'POLITICIAN',
    'CELEBRITY',
    'HISTORICAL',
    'OTHER'
);
CREATE TYPE event_type AS ENUM ('BIRTHDAY', 'MEMORIAL', 'WEDDING_ANNIVERSARY', 'RELATIONSHIP_ANNIVERSARY', 'WORK_ANNIVERSARY', 'CUSTOM');

CREATE TYPE fuel_type AS ENUM (
    'DIESEL',
    'SUPER_E10',
    'SUPER_E5',
    'SUPER_PLUS',
    'PREMIUM_DIESEL',
    'LPG',
    'CNG',
    'ELECTRIC',
    'HYDROGEN',
    'OTHER'
);

CREATE TYPE fueling_type AS ENUM (
    'FULL',
    'PARTIAL',
    'INITIAL'
);

CREATE TYPE driving_style AS ENUM (
    'ECONOMICAL',
    'NORMAL',
    'FAST'
);

CREATE TYPE tire_type AS ENUM (
    'SUMMER',
    'WINTER',
    'ALL_SEASON'
);

CREATE TYPE station_type AS ENUM (
    'GAS_STATION',
    'CHARGING_STATION',
    'H2_STATION',
    'OTHER'
);

CREATE TYPE plug_type AS ENUM (
    'CCS_TYPE2',
    'CHADEMO',
    'GBT',
    'OTHER',
    'TESLA',
    'TYPE_1',
    'TYPE_2',
    'UNKNOWN'
);

CREATE TYPE car_expense_type AS ENUM (
    'MAINTENANCE',
    'REPAIR',
    'TIRE_CHANGE',
    'OIL_CHANGE',
    'INSURANCE',
    'TAX',
    'INSPECTION',
    'TUNING',
    'ACCESSORIES',
    'PURCHASE_PRICE',
    'OTHER',
    'CARE',
    'LEASING_RATE',
    'REGISTRATION',
    'FINANCING_RATE',
    'REFUND',
    'FINE',
    'PARKING_FEE',
    'TOLL',
    'SPARE_PARTS',
    'CHARGING_BASE_FEE',
    'DIGITAL_SERVICES',
    'GHG_QUOTA'
);

CREATE TYPE drone_category AS ENUM (
    'C0',
    'C1',
    'C2',
    'C3',
    'C4'
);

CREATE TYPE gift_direction AS ENUM (
    'GIVEN',
    'RECEIVED'
);

CREATE TYPE gift_occasion AS ENUM (
    'CHRISTMAS',
    'BIRTHDAY',
    'ANNIVERSARY',
    'WEDDING',
    'VALENTINES_DAY',
    'MOTHERS_DAY',
    'FATHERS_DAY',
    'EASTER',
    'GRADUATION',
    'HOUSEWARMING',
    'THANK_YOU',
    'JUST_BECAUSE',
    'OTHER'
);

CREATE TYPE gift_status AS ENUM (
    'IDEA',
    'PLANNED',
    'ORDERED',
    'BOUGHT',
    'WRAPPED',
    'GIVEN',
    'RECEIVED',
    'CANCELLED'
);

CREATE TYPE date_category AS ENUM (
    'ACTIVITY',
    'CINEMA',
    'CLUB',
    'COFFEE',
    'CONCERT',
    'COOKING_AT_HOME',
    'DINNER',
    'DRINKS',
    'FESTIVAL',
    'KARAOKE',
    'LAKE',
    'MUSEUM',
    'NETFLIX',
    'PICNIC',
    'SAUNA',
    'SHOPPING',
    'SWIMMING_POOL',
    'VACATION',
    'WALK',
    'WEEKEND_TRIP',
    'WELLNESS',
    'ZOO',
    'OTHER'
);

CREATE TYPE date_status AS ENUM (
    'IDEA',
    'PLANNED',
    'COMPLETED',
    'CANCELLED'
);

CREATE TYPE account_type AS ENUM (
    'ASSET',
    'BANK',
    'CASH',
    'CREDIT',
    'LIABILITY',
    'INCOME',
    'EXPENSE',
    'EQUITY'
);

CREATE TYPE reconcile_state AS ENUM (
    'NEW',
    'CLEARED',
    'RECONCILED'
);

CREATE TYPE schedule_frequency AS ENUM (
    'DAILY',
    'WEEKLY',
    'BIWEEKLY',
    'MONTHLY',
    'QUARTERLY',
    'YEARLY'
);

CREATE TYPE employment_type AS ENUM (
    'REGULAR',
    'WERKSTUDENT',
    'MINIJOB',
    'MIDIJOB'
);

CREATE TYPE pay_type AS ENUM (
    'HOURLY',
    'MONTHLY_FIXED'
);

CREATE TYPE special_payment_type AS ENUM (
    'WEIHNACHTSGELD',
    'URLAUBSGELD',
    'BONUS',
    'OVERTIME_PAYOUT',
    'OTHER'
);

CREATE TYPE health_insurance_type AS ENUM (
    'GKV',
    'PKV',
    'NONE'
);

CREATE TYPE care_insurance_type AS ENUM (
    'GPV',
    'PPV',
    'NONE'
);

CREATE TYPE pension_insurance_type AS ENUM (
    'GRV',
    'MINIJOB_OPT_OUT',
    'NONE'
);

CREATE TYPE tax_item_direction AS ENUM (
    'INCOME',
    'EXPENSE'
);

CREATE TYPE tax_filing_status AS ENUM (
    'SINGLE',
    'MARRIED_JOINT'
);

CREATE TYPE tax_document_type AS ENUM (
    'INVOICE',
    'PAYSLIP_MONTHLY',
    'LOHNSTEUERBESCHEINIGUNG',
    'DONATION_RECEIPT',
    'INSURANCE_CERTIFICATE',
    'BANK_TAX_CERTIFICATE',
    'RENTAL_STATEMENT',
    'OTHER'
);

CREATE TYPE document_category AS ENUM (
    'WARRANTY',
    'INSURANCE',
    'UNIVERSITY_CERTIFICATE',
    'VEHICLE_PAPER',
    'MEDICAL_LAB',
    'ID_PASSPORT',
    'CONTRACT_DOC',
    'RECEIPT_INVOICE',
    'TAX_RECORD',
    'OTHER'
);

CREATE TYPE lab_result_category AS ENUM (
    'BLOOD_PANEL',
    'VITAMINS_MINERALS',
    'HORMONES_THYROID',
    'METABOLIC_LIPIDS',
    'LIVER_KIDNEY',
    'INFLAMMATION',
    'DRUG_LEVEL',
    'URINE_OTHER'
);

CREATE TYPE lab_result_flag AS ENUM (
    'LOW',
    'NORMAL',
    'HIGH',
    'CRITICAL_LOW',
    'CRITICAL_HIGH',
    'SUBTHERAPEUTIC',
    'THERAPEUTIC',
    'SUPRATHERAPEUTIC',
    'UNKNOWN'
);

CREATE TYPE drug_level_timing AS ENUM (
    'NOT_APPLICABLE',
    'TROUGH',
    'PEAK',
    'RANDOM',
    'STEADY_STATE'
);

CREATE TYPE medication_category AS ENUM (
    'PRESCRIPTION',
    'OTC',
    'SUPPLEMENT'
);

CREATE TYPE receipt_draft_status AS ENUM (
    'QUEUED',
    'RUNNING',
    'NEEDS_REVIEW',
    'BOOKED',
    'DISCARDED',
    'FAILED'
);
