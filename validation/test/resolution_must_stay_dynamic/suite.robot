*** Settings ***
Library    OperatingSystem

*** Test Cases ***
Environment Value
    ${kw}    Get Environment Variable    KW_FROM_ENV
    Run Keyword    ${kw}

Random Value
    ${kw}    Evaluate    random.choice(['Target Keyword A', 'Target Keyword B'])    modules=random
    Run Keyword    ${kw}

Undefined Variable
    Run Keyword    ${CLI_KW}

Wrapper Called With Unknown
    Run Wrapper    ${CLI_KW}

Branch One Side Unknown
    IF    ${UNKNOWN_FLAG}
        ${kw}    Get Environment Variable    KW_FROM_ENV
    ELSE
        ${kw}    Set Variable    Target Keyword A
    END
    Run Keyword    ${kw}

Unknown Evaluate Assigns The Name
    ${kw}    Evaluate    'Target Keyword ' + str(len('${UNKNOWN}'))
    Run Keyword    ${kw}

*** Keywords ***
Run Wrapper
    [Arguments]    ${name}
    Run Keyword    ${name}

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
