*** Settings ***
Library          OperatingSystem

*** Test Cases ***
T1 Two Literal Names Chosen By Condition
    ${cond}    Get Environment Variable    COND    default=no
    ${n}    Set Variable If    '${cond}' == 'yes'    Alpha Step    Beta Step
    Run Keyword    ${n}

T2 Branch Assigned Name In A Helper
    Pick And Run    yes

T3 One Branch From Environment Control
    ${cond}    Get Environment Variable    COND    default=no
    ${other}    Get Environment Variable    STEP_NAME
    ${n}    Set Variable If    '${cond}' == 'yes'    Alpha Step    ${other}
    Run Keyword    ${n}


*** Keywords ***
Pick And Run
    [Arguments]    ${flag}
    IF    '${flag}' == 'yes'
        ${n}    Set Variable    Alpha Step
    ELSE
        ${n}    Set Variable    Beta Step
    END
    Run Keyword    ${n}

Alpha Step
    No Operation

Beta Step
    No Operation
