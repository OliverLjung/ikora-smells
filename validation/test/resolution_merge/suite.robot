*** Settings ***
Library          Collections
Library          OperatingSystem

*** Variables ***
&{FIRST}     one=Alpha Step
&{SECOND}    two=Beta Step

*** Test Cases ***
M1 Two Known Dicts Merged Literal Key
    ${all}    Evaluate    {**$FIRST, **$SECOND}
    ${n}    Get From Dictionary    ${all}    two
    Run Keyword    ${n}

M2 Comprehension Over Merged Dicts Key From Loop
    ${all}    Evaluate    {k: v for k, v in {**$FIRST, **$SECOND}.items()}
    FOR    ${key}    IN    one    two
        ${n}    Get From Dictionary    ${all}    ${key}
        Run Keyword    ${n}
    END

M3 One Operand Value From Environment Control
    ${extra}    Get Environment Variable    STEP_NAME
    &{third}    Create Dictionary    three=${extra}
    ${all}    Evaluate    {**$FIRST, **$third}
    ${n}    Get From Dictionary    ${all}    three
    Run Keyword    ${n}


*** Keywords ***
Alpha Step
    No Operation

Beta Step
    No Operation
