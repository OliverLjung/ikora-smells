*** Settings ***
Library      Collections
Variables    commands.yaml

*** Test Cases ***
L1 Literal Index
    Run Keyword    ${CMDS_A}[start][0]

L2 Get From Variable File Dict
    ${parts}    Get From Dictionary    ${CMDS_A}    start
    Run Keyword    ${parts}[0]

L3 Key As Wrapper Argument
    Run Simple    start

L4 Evaluate Merge Literal Key
    ${all}    Evaluate    {**$CMDS_A, **$CMDS_B}
    ${parts}    Get From Dictionary    ${all}    stop
    Run Keyword    ${parts}[0]

Literal Command
    Run Command    start

Other Command
    Run Command    stop

Command From Loop
    FOR    ${c}    IN    start    stop
        Run Command    ${c}
    END

*** Keywords ***
Run Simple
    [Arguments]    ${command}
    ${parts}    Get From Dictionary    ${CMDS_A}    ${command}
    Run Keyword    ${parts}[0]

Run Command
    [Arguments]    ${command}
    ${all}      Evaluate    {**$CMDS_A, **$CMDS_B}
    ${parts}    Get From Dictionary    ${all}    ${command}
    ${kw}       Set Variable    ${parts}[0]
    ${args}     Evaluate    $parts[1:]
    Run Keyword    ${kw}    @{args}

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
