*** Settings ***
Library          Collections
Variables        data_names.yaml

*** Variables ***
${SECTION_NAME}    Probe Red

*** Test Cases ***
Z01 Variable File Name Kept After An Unmodelled Keyword
    Should Not Contain    abc    x
    Run Keyword    ${NAME_A}

Z01a Variable File Name Kept In A Called Keyword After An Unmodelled Keyword In The Caller
    Should Not Contain    abc    x
    Run Named From File

Z01b Variable File Name With No Keyword In Between
    Run Keyword    ${NAME_A}

Z01c Variable File Table Lookup After An Unmodelled Keyword
    Should Not Contain    abc    x
    ${parts}    Get From Dictionary    ${TABLE}    key one
    Run Keyword    ${parts}[0]

Z01d Suite Variables Section Name Kept After An Unmodelled Keyword
    Should Not Contain    abc    x
    Run Keyword    ${SECTION_NAME}

Z01e Suite Variables Section Name With No Keyword In Between
    Run Keyword    ${SECTION_NAME}

*** Keywords ***
Run Named From File
    Run Keyword    ${NAME_A}

Probe Red
    No Operation
