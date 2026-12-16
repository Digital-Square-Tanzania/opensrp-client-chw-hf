// The row key identifies the indicator. The number is the workbook's display label.
const rows = [
  [null, "E1.", "CLIENT REGISTRATION", "USAJILI WA WATEJA"],
  [
    "enrollment",
    "1.",
    "New clients registered during the reporting period",
    "Idadi ya wateja wapya waliosajiliwa katika kipindi cha ripoti",
  ],
  [null, "E2.", "PREVENTION", "KINGA"],
  [
    "minimum-package",
    "2.",
    "Clients at higher risk of HIV reached with the minimum prevention package during the reporting period",
    "Idadi ya wateja walio katika hatari zaidi ya maambukizi ya VVU waliofikiwa na huduma za kinga za msingi (minimum package) katika kipindi cha ripoti",
  ],
  [
    "gbv",
    "3.",
    "Clients who received gender-based violence services during the reporting period",
    "Idadi ya wateja waliopata huduma za ukatili wa kijinsia katika kipindi cha ripoti",
  ],
  [
    "sti",
    "4.",
    "Clients screened for sexually transmitted infections during the reporting period",
    "Idadi ya wateja waliochunguzwa maambukizi ya magonjwa ya ngono katika kipindi cha ripoti",
  ],
  [
    "hbv",
    "5.",
    "Clients screened for hepatitis B during the reporting period",
    "Idadi ya wateja waliochunguzwa maambukizi ya homa ya ini B (Hepatitis B) katika kipindi cha ripoti",
  ],
  [
    "hcv",
    "6.",
    "Clients screened for hepatitis C during the reporting period",
    "Idadi ya wateja waliochunguzwa maambukizi ya homa ya ini C (Hepatitis C) katika kipindi cha ripoti",
  ],
  [
    "prep-assessed",
    "7.",
    "Clients assessed for PrEP",
    "Idadi ya wateja waliotathiminiwa kutumia huduma za dawa kinga",
  ],
  [
    "prep-eligible",
    "8.",
    "Clients eligible to start PrEP during the reporting period",
    "Idadi ya wateja wanaostahili kuanza dawa kinga katika kipindi cha ripoti",
  ],
  [
    "prep-start",
    "9.",
    "New clients who started PrEP during the reporting period",
    "Idadi ya wateja wapya ambao wameanza kutumia dawa kinga katika kipindi cha ripoti",
  ],
  [
    "oral-start",
    "9.1",
    "Clients who started oral PrEP",
    "Idadi ya wateja walioanza dawa kinga za vidonge (Oral PrEP)",
  ],
  [
    "injectable-start",
    "9.2",
    "Clients who started injectable PrEP",
    "Idadi ya wateja walioanza dawa kinga za sindano (Injectable PrEP)",
  ],
  [
    "prep-len-restart",
    "",
    "Clients restarting PrEP after more than 28 weeks without a LEN injection or bridging tablets",
    "Wateja walioanza tena PrEP baada ya zaidi ya wiki 28 bila sindano wala vidonge vya LEN",
  ],
  [
    "prep-continuing",
    "11.",
    "Clients continuing PrEP during the reporting period (excluding new clients)",
    "Idadi ya wateja wanaoendelea kutumia dawa kinga katika kipindi cha ripoti (Isipokuwa wateja Wapya)",
  ],
  [
    "oral-continuing",
    "11.1",
    "Clients who received oral PrEP while continuing",
    "Idadi ya wateja waliopata dawa kinga za vidonge (Oral PrEP)",
  ],
  [
    "injectable-continuing",
    "11.2",
    "Clients who received injectable PrEP while continuing",
    "Idadi ya wateja waliopata dawa kinga za sindano (Injectable PrEP)",
  ],
  [
    "oral-return-one-month",
    "12.",
    "Clients who returned for oral PrEP one month after starting",
    "Idadi ya wateja waliokuja kuchukua dawa kinga (Oral PrEP) mwezi mmoja baada ya kuanzishiwa",
  ],
  [
    "oral-return-six-months",
    "12.1.",
    "Clients who returned for oral PrEP six months after starting",
    "Idadi ya wateja waliokuja kuchukua dawa kinga (Oral PrEP) miezi 6 baada ya kuanzishiwa",
  ],
  [
    "injectable-return-six-months",
    "12.2.",
    "Clients who returned for injectable PrEP six months after starting",
    "Idadi ya wateja waliokuja kuchukua dawa kinga (Injectable PrEP) miezi 6 baada ya kuanzishiwa",
  ],
  [
    "oral-to-injectable",
    "22.1.",
    "Clients who switched from oral to injectable PrEP during the reporting period",
    "Idadi ya wateja waliohama kutoka kwenye Oral PrEP kwenda kwenye Injectable PrEP katika kipindi cha ripoti",
  ],
  [
    "injectable-to-oral",
    "22.2.",
    "Clients who switched from injectable to oral PrEP during the reporting period",
    "Idadi ya wateja waliohama kutoka kwenye Injectable PrEP kwenda kwenye Oral PrEP katika kipindi cha ripoti",
  ],
  [
    "prep-stop",
    "14a.",
    "Clients who stopped PrEP for any reason during the reporting period",
    "Idadi ya wateja walioacha dawa kinga kwa sababu yoyote ile katika kipindi cha ripoti",
  ],
  [null, "14b.", "Reasons for stopping PrEP", "Sababu za kuacha dawa kinga"],
  [
    "stop-hiv",
    "i.",
    "HIV seroconversion",
    "Ameambukizwa VVU (Sero-convention)",
  ],
  [
    "stop-side-effects",
    "ii.",
    "Medication side effects or allergy",
    "Madhara ya Dawa au allergy",
  ],
  ["stop-adherence", "iii.", "Poor adherence", "Matumizi hafifu"],
  [
    "stop-client-decision",
    "iv.",
    "Client decided to stop",
    "Mteja ameamua kuacha",
  ],
  ["stop-other", "v.", "Other", "Nyinginezo"],
  [
    "stop-no-risk",
    "vi.",
    "Client stopped because they were no longer at risk",
    "Mteja ameacha,hayupo katika hali hatarishi",
  ],
  [
    "family-planning",
    "15.",
    "Clients who received family planning services during the reporting period",
    "Idadi ya wateja waliopata huduma za uzazi wa mpango katika kipindi cha ripoti",
  ],
  [null, "E3.", "HIV CASCADE", "HIV CASCADE"],
  [
    "hiv-tested",
    "16.1",
    "Clients who tested for HIV and received their results during the reporting period",
    "Idadi ya wateja waliopimwa na kupokea majibu katika kipindi cha ripoti",
  ],
  [
    "hiv-positive",
    "16.2",
    "Clients who received a positive HIV test result during the reporting period",
    "Idadi ya wateja wenye majibu Chanya ya VVU katika kipindi cha ripoti",
  ],
  [
    "ctc-enrollment",
    "16.3",
    "First documented confirmation of CTC enrollment",
    "Uthibitisho wa kwanza uliorekodiwa wa usajili katika huduma ya Tiba na Matunzo",
  ],
  [
    "art-initiation",
    "16.4",
    "First documented confirmation of ART initiation",
    "Uthibitisho wa kwanza uliorekodiwa wa kuanza ART",
  ],
  [null, "E4.", "TB SCREENING", "UCHUNGUZI WA KIFUA KIKUU"],
  [
    "tb",
    "17.",
    "Clients screened for tuberculosis during the reporting period",
    "Idadi ya wateja waliochunguzwa kifua kikuu katika kipindi cha ripoti",
  ],
  [
    null,
    "E5.",
    "CONDOMS AND HEALTH EDUCATION MATERIALS",
    "KONDOMU NA VIPEPERUSHI VYA ELIMU YA AFYA",
  ],
  [
    "female-condoms",
    "18.",
    "Female condoms distributed during the reporting period (pieces)",
    "Idadi ya kondomu za kike(pcs) zilizogawiwa katika kipindi cha ripoti",
  ],
  [
    "male-condoms",
    "19.",
    "Male condoms distributed during the reporting period (pieces)",
    "Idadi ya kondomu za kiume(pcs) zilizogawiwa katika kipindi cha ripoti",
  ],
];

const adultAges = [
  "15-19",
  "20-24",
  "25-29",
  "30-34",
  "35-39",
  "40-44",
  "45-49",
  ">=50",
];
const allAges = ["<10", "10-14", ...adultAges];
const groups = [
  ["total", "Grand total", "Jumla Kuu", [], []],
  ["pwid", "People who inject drugs", "Wajidunga", ["ME", "KE"], allAges],
  [
    "pwud",
    "People who use drugs by other routes",
    "Watumiaji wa njia nyingine za dawa za kulevya",
    ["ME", "KE"],
    allAges,
  ],
  [
    "fsw",
    "Women at high risk (WHR)",
    "Wanawake walio katika hatari zaidi (WHR)",
    ["KE"],
    allAges,
  ],
  [
    "msm",
    "Men at high risk (MHR)",
    "Wanaume walio katika hatari zaidi (MHR)",
    ["ME"],
    allAges,
  ],
  [
    "agyw",
    "Vulnerable adolescent girls and young women (vAGYW)",
    "Wasichana rika balehe na wanawake vijana (vAGYW)",
    ["KE"],
    ["15-19", "20-24"],
  ],
  [
    "fisherfolk",
    "Fisherfolk at risk",
    "Wavuvi walio katika hatari",
    ["ME", "KE"],
    adultAges,
  ],
  [
    "miners",
    "Miners at risk",
    "Wachimba Madini walio katika hatari",
    ["ME", "KE"],
    adultAges,
  ],
  [
    "serodiscordant_couple",
    "Serodiscordant partners",
    "Wenza wenye majibu kinzani",
    ["ME", "KE"],
    adultAges,
  ],
  [
    "long_distance_truck_drivers",
    "Long-distance drivers at risk",
    "Madereva wa Masafa Marefu walio katika hatari",
    ["ME", "KE"],
    adultAges,
  ],
  [
    "pregnant",
    "Pregnant women at risk",
    "Wajawazito walio katika hatari",
    ["KE"],
    adultAges,
  ],
  [
    "breastfeeding",
    "Breastfeeding women at risk",
    "Wanaonyonyesha walio katika hatari",
    ["KE"],
    adultAges,
  ],
];

function add(parent, tag, value) {
    const element = document.createElement(tag);
    if (value !== undefined) element.textContent = value;
    parent.appendChild(element);
    return element;
}

function renderTable(report, data, group, sw) {
    const [key, enLabel, swLabel, sexes, ages] = group;
    const columns = [key];
    const table = add(add(report, 'div'), 'table');
    table.parentElement.className = 'table-wrapper';
    add(table, 'caption', sw ? swLabel : enLabel);
    const thead = add(table, 'thead');
    const header = add(thead, 'tr');
    const indicators = add(header, 'th', sw ? 'SEHEMU E: VIASHIRIA' : 'SECTION E: INDICATORS');
    const total = add(header, 'th', key === 'total' ? (sw ? swLabel : enLabel) : (sw ? 'Jumla' : 'Total'));
    indicators.scope = total.scope = 'col';
    if (sexes.length) {
        indicators.rowSpan = total.rowSpan = 2;
        const ageHeader = add(thead, 'tr');
        for (const sex of sexes) {
            const male = sex === 'ME';
            const heading = add(header, 'th', sw ? (male ? 'Wanaume' : 'Wanawake') : (male ? 'Men' : 'Women'));
            heading.colSpan = ages.length;
            for (const age of ages) {
                add(ageHeader, 'th', age).scope = 'col';
                columns.push([key, sex, age].join('|'));
            }
        }
    }
    const body = add(table, 'tbody');
    for (const [indicator, number, english, swahili, available = true] of rows) {
        const row = add(body, 'tr');
        const title = add(row, 'th', number + ' ' + (sw ? swahili : english));
        title.scope = 'row';
        if (indicator === null) {
            title.className = 'section';
            title.colSpan = columns.length + 1;
            continue;
        }
        row.dataset.indicator = indicator;
        for (const column of columns) {
            const value = data && available ? (data[indicator + '|' + column] ?? 0) : '—';
            const cell = add(row, 'td', value);
            if (column === key) cell.className = 'total';
        }
    }
}

function renderMonthlyReport() {
    const raw = Android.getData('kvp_monthly_reports');
    const data = raw ? JSON.parse(raw).nameValuePairs : null;
    const sw = data?.language === 'sw';
    document.documentElement.lang = sw ? 'sw' : 'en';
    document.getElementById('report-heading').textContent = sw ? 'Ripoti ya mwezi ya MARP' : 'MARPs monthly report';
    document.getElementById('report_period').textContent = Android.getDataPeriod();
    document.getElementById('reporting_facility').textContent = Android.getReportingFacility();
    const pendingSplit = data && Object.keys(data).some(key => key.endsWith('|pregnancy-unknown'));
    const missingStatus = sw
        ? 'Jumla kuu inajumuisha wateja ambao hali yao ya ujauzito au kunyonyesha haikuthibitishwa siku ya huduma.'
        : 'The grand total includes clients whose pregnancy or breastfeeding status could not be verified on the service day.';
    const notes = document.getElementById('notes');
    notes.hidden = !pendingSplit;
    notes.textContent = pendingSplit ? missingStatus : '';
    const report = document.getElementById('report');
    report.textContent = '';
    for (const group of groups) renderTable(report, data, group, sw);
}

document.addEventListener('DOMContentLoaded', renderMonthlyReport);
