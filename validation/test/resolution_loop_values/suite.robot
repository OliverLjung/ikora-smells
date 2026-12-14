*** Settings ***
Library          Collections
Library          stub_lib.py

*** Variables ***
&{TABLE}         first=&{ENTRY}
&{ENTRY}         data=x

*** Test Cases ***
R00 Loop After Runtime Branch That Only Appends
    ${names}    Create List    Red
    ${flag}    Stub Flag
    IF    ${flag}
        Append To List    ${names}    Blue
    END
    FOR    ${color}    IN    @{names}
        ${target}    Catenate    Step    ${color}
        Run Keyword    ${target}
    END

R01 Loop After Runtime Branch That Appends And Calls A Keyword
    ${names}    Create List    Red
    ${flag}    Stub Flag
    IF    ${flag}
        Append To List    ${names}    Blue
        Patch Entry    first
    END
    FOR    ${color}    IN    @{names}
        ${target}    Catenate    Step    ${color}
        Run Keyword    ${target}
    END

R01a Runtime String Condition And Direct Name
    ${names}    Create List    Red
    ${mode}    Stub Text
    IF    "x" in "${mode}"
        Append To List    ${names}    Blue
        Patch Entry    first
    END
    FOR    ${color}    IN    @{names}
        Run Keyword    Step ${color}
    END

R01b Keyword Call Only In Runtime Branch Then Known Loop
    ${flag}    Stub Flag
    IF    ${flag}
        Patch Entry    first
    END
    FOR    ${color}    IN    Red    Blue
        Run Keyword    Step ${color}
    END

R01c Keyword Call In Runtime Branch Then Known Name
    ${name}    Set Variable    Step Red
    ${flag}    Stub Flag
    IF    ${flag}
        Patch Entry    first
    END
    Run Keyword    ${name}

*** Keywords ***
Patch Entry
    [Arguments]    ${key}
    ${data}    Stub Text
    Set To Dictionary    ${TABLE.${key}}    data    ${data}

Step Red
    No Operation

Step Blue
    No Operation
