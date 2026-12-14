*** Settings ***

*** Variables ***
${ROWS}    ${{[{'name': 'x', 'port': 1, 'host': 'h1'}, {'name': 'y', 'port': 2, 'host': 'h2'}]}}

*** Test Cases ***
B1 Item Helper In Nested Loop
    FOR    ${i}    IN RANGE    12
        FOR    ${j}    IN RANGE    12
            ${n}    ${p}    ${h}=    Pick Entry    ${ROWS}    a
        END
    END
    Log    after

B2 Item Helper In Nested Loop Twin
    FOR    ${i}    IN RANGE    12
        FOR    ${j}    IN RANGE    12
            ${n}    ${p}    ${h}=    Pick Entry    ${ROWS}    a
        END
    END
    Log    after

B3 Item Helper Once Control
    ${n}    ${p}    ${h}=    Pick Entry    ${ROWS}    b
    Log    after

*** Keywords ***
Pick Entry
    [Arguments]    ${rows}    ${mode}
    IF    '${mode}' == 'a'
        RETURN    ${rows}[0][name]    ${rows}[0][port]    ${rows}[0][host]
    ELSE IF    '${mode}' == 'b'
        RETURN    ${rows}[1][name]    ${rows}[1][port]    ${rows}[1][host]
    ELSE
        Fail    unknown mode
    END
