*** Settings ***
Library          Collections
Library          String
Library          stub_lib.py
Variables        data.yaml

*** Test Cases ***
W01 Name Set Before A Loop Used In Every Iteration
    ${name}    Set Variable    Probe Red
    FOR    ${value}    IN    x    y
        Run Keyword    ${name}    ${value}
    END

W01a Name Set In Outer Loop Used In Inner Loop
    FOR    ${key}    IN    a    b
        ${name}    Set Variable    Probe Red
        FOR    ${value}    IN    x    y
            Run Keyword    ${name}    ${value}
        END
    END

W01b Name Set Before A Loop With An Unmodelled Keyword After The Call In The Body
    ${name}    Set Variable    Probe Plain
    FOR    ${value}    IN    x    y
        Run Keyword    ${name}    ${value}
        Should Not Contain    ${value}    q
    END

W01c Name Set Before A Loop Callee Uses A Keyword That Keeps The State
    ${name}    Set Variable    Probe Kept
    FOR    ${value}    IN    x    y
        Run Keyword    ${name}    ${value}
    END

W01d Name Used Twice In Straight Line Callee Uses An Unmodelled Keyword
    ${name}    Set Variable    Probe Red
    Run Keyword    ${name}    x
    Run Keyword    ${name}    y

R02 Loop After Runtime Branch That Patches A Variable File Dictionary
    ${names}    Create List    Red
    ${flag}    Stub Flag
    IF    ${flag}
        Append To List    ${names}    Blue
        Patch Table    first
    END
    FOR    ${color}    IN    @{names}
        Run Keyword    Step ${color}
    END

R02a Loop After Runtime Branch That Calls A Path Lookup Helper
    ${names}    Create List    Red
    ${flag}    Stub Flag
    IF    ${flag}
        Append To List    ${names}    Blue
        ${found}    Lookup Path    ${TABLE}    first.data
    END
    FOR    ${color}    IN    @{names}
        Run Keyword    Step ${color}
    END

R02b Loop After Straight Line Call To A Path Lookup Helper
    ${names}    Create List    Red    Blue
    ${found}    Lookup Path    ${TABLE}    first.data
    FOR    ${color}    IN    @{names}
        Run Keyword    Step ${color}
    END

*** Keywords ***
Probe Red
    [Arguments]    ${value}
    Should Not Contain    ${value}    q

Probe Plain
    [Arguments]    ${value}
    No Operation

Probe Kept
    [Arguments]    ${value}
    Should Contain    ${value}    ${value}

Patch Table
    [Arguments]    ${key}
    ${data}    Stub Text
    Set To Dictionary    ${TABLE.${key}}    data    ${data}

Lookup Path
    [Arguments]    ${dictionary}    ${path}
    ${parts}    Split String    ${path}    separator=.
    ${current}    Set Variable    ${dictionary}
    FOR    ${part}    IN    @{parts}
        ${status}    ${value}    Run Keyword And Ignore Error    Get From Dictionary    ${current}    ${part}
        IF    "${status}" == "FAIL"
            Fail    missing path
        END
        ${current}    Set Variable    ${value}
    END
    RETURN    ${current}

Step Red
    No Operation

Step Blue
    No Operation
