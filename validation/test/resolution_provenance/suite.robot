*** Settings ***
Library          OperatingSystem
Library          stub_lib.py

*** Test Cases ***
P01 Environment Value
    ${kw}    Get Environment Variable    R13_KW_FROM_ENV
    Run Keyword    ${kw}

P02 Library Return Value
    ${kw}    Stub Text
    Run Keyword    ${kw}

P03 Unsupported Evaluate
    ${kw}    Evaluate    random.choice(['Step Red', 'Step Blue'])    modules=random
    Run Keyword    ${kw}

P04 Undefined Variable
    Run Keyword    ${R13_NEVER_DEFINED}

P05 Unknown Keyword Argument
    Call Given Name    ${R13_NEVER_DEFINED}

P06 Branch Join With One Runtime Side
    ${flag}    Stub Flag
    IF    ${flag}
        ${kw}    Stub Text
    ELSE
        ${kw}    Set Variable    Step Red
    END
    Run Keyword    ${kw}

P07 Loop Over Runtime List
    ${names}    Stub Parts
    FOR    ${kw}    IN    @{names}
        Run Keyword    ${kw}
    END

*** Keywords ***
Call Given Name
    [Arguments]    ${name}
    Run Keyword    ${name}

Step Red
    [Arguments]    @{a}    &{k}
    No Operation

Step Blue
    [Arguments]    @{a}    &{k}
    No Operation
