*** Settings ***
Library          Collections

*** Variables ***
&{CFG}     site=a
${FLAG}    ${TRUE}

*** Test Cases ***
R1 First Test Switches Many Times
    Switch Site    a
    Switch Site    b
    Switch Site    c
    Switch Site    d
    Switch Site    e
    Switch Site    f
    Switch Site    g
    Switch Site    h
    Switch Site    i
    Switch Site    j
    Log    done

R2 Second Test Switches Many Times
    Switch Site    a
    Switch Site    b
    Switch Site    c
    Switch Site    d
    Switch Site    e
    Switch Site    f
    Switch Site    g
    Switch Site    h
    Switch Site    i
    Switch Site    j
    Log    done

R3 Control Switches Twice
    Switch Site    a
    Switch Site    b
    Log    done

*** Keywords ***
Switch Site
    [Arguments]    ${name}
    Set To Dictionary    ${CFG}    site=${name}
    Set Suite Variable    ${CURRENT}    ${name}
    IF    ${FLAG}
        Append To List    ${CFG}[site]    ${name}
    END
