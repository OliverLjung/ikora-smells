*** Settings ***
Library          Collections

*** Test Cases ***
Q1 Mixed Helper In Nested Loop
    FOR    ${i}    IN RANGE    12
        FOR    ${j}    IN RANGE    12
            Collect Values    ${i}
        END
    END
    Log    after

Q2 Mixed Helper In Nested Loop Twin
    FOR    ${i}    IN RANGE    12
        FOR    ${j}    IN RANGE    12
            Collect Values    ${i}
        END
    END
    Log    after

Q3 Mixed Helper Once Control
    Collect Values    a
    Log    after

*** Keywords ***
Collect Values
    [Arguments]    ${key}
    ${data}=    Create Dictionary    k=${key}
    ${vals}=    Collections.Get Dictionary Values    ${data}
    Append To List    ${vals}    ${key}
    ${n}=    Collections.Get Length    ${vals}
    RETURN    ${n}
