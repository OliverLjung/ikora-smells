*** Settings ***
Library      Collections
Library      String
Variables    cmds.yaml

*** Test Cases ***
A Three Dict Merge Literal Key
    Run Cmd Merge    cmd-b

B Replace String With Unknown
    Run Cmd Replace    cmd-a

C Key Normalising Comprehension
    Run Cmd Comprehension    cmd-a

D Membership Guard
    Run Cmd Guard    cmd-a

F Key From Data Rows
    FOR    ${op}    IN    @{OPS_A}
        IF    "${op}[0]" == "CLI"
            ${cmd}    Set Variable    ${op[1]}
        END
        Run Cmd Merge    ${cmd}
    END

G Key Unknown Table Known
    Run Cmd Merge    ${UNKNOWN}

*** Keywords ***
Run Cmd Merge
    [Arguments]    ${command}
    ${all}    Evaluate    {**$CMDS_A, **$CMDS_B, **$CMDS_C}
    ${parts}    Get From Dictionary    ${all}    ${command}
    ${kw}    Set Variable    ${parts}[0]
    Run Keyword    ${kw}

Run Cmd Replace
    [Arguments]    ${command}
    ${day}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    ${command}    Replace String    ${command}    DATE_TOKEN    ${day}
    ${parts}    Get From Dictionary    ${CMDS_A}    ${command}
    Run Keyword    ${parts}[0]

Run Cmd Comprehension
    [Arguments]    ${command}
    ${all}    Evaluate    {k.replace('DATE_TOKEN', 'x'): v for k, v in $CMDS_A.items()}
    ${parts}    Get From Dictionary    ${all}    ${command}
    Run Keyword    ${parts}[0]

Run Cmd Guard
    [Arguments]    ${command}
    IF    "${command}" not in $CMDS_A
        Fail    unknown ${command}
    END
    ${parts}    Get From Dictionary    ${CMDS_A}    ${command}
    Run Keyword    ${parts}[0]

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
