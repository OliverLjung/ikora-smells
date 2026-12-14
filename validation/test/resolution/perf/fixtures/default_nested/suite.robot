*** Settings ***

*** Variables ***
&{CONF}      space=alpha
${CLIENT}    ${{dict()}}

*** Test Cases ***
N1 Default Helper In Nested Loop
    FOR    ${i}    IN RANGE    12
        FOR    ${j}    IN RANGE    12
            Names In Space
        END
    END
    Log    after

N2 Default Helper In Nested Loop Twin
    FOR    ${i}    IN RANGE    12
        FOR    ${j}    IN RANGE    12
            Names In Space
        END
    END
    Log    after

N3 Default Helper Once Control
    Names In Space
    Log    after

*** Keywords ***
Names In Space
    [Arguments]    ${space}=${CONF}[space]
    ${items}=    Call Method    ${CLIENT}    list    ${space}
    ${names}=    Evaluate    [i.name for i in $items]
    RETURN    ${names}
