*** Settings ***
Library          Collections

*** Variables ***
&{TABLE}    a=Target Keyword A    b=Target Keyword B

*** Test Cases ***
G1 Default Parameter Value
    Fetch    a

G2 Explicit Positional Argument
    Fetch    a    ${TABLE}

G3 Explicit Named Argument
    Fetch    a    source=${TABLE}

G4 Unknown Source Argument Control
    Fetch    a    ${UNKNOWN_TABLE}


*** Keywords ***
Fetch
    [Arguments]    ${key}    ${source}=${TABLE}
    Run Keyword    ${source}[${key}]

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
