*** Settings ***
Library          Collections
Variables        table.yaml

*** Test Cases ***
C1 Nested Name Loop Row Item Assigned In If
    FOR    ${name}    IN    ROWS_A
        FOR    ${row}    IN    @{${name}}
            IF    "${row}[0]" == "CLI"
                ${key}    Set Variable    ${row}[1]
            END
            Run Cmd    ${key}
        END
    END

C2 Rows Filtered By Evaluate Then Loop
    ${rows}    Copy List    ${ROWS_A}
    ${rows}    Evaluate    [r for r in $rows if r[0] == 'CLI']
    FOR    ${row}    IN    @{rows}
        Run Cmd    ${row}[1]
    END

C3 Literal Key Control
    Run Cmd    cmd-a

C4 Unknown Key Control
    Run Cmd    ${UNKNOWN_KEY}


*** Keywords ***
Run Cmd
    [Arguments]    ${command}
    ${parts}    Get From Dictionary    ${CMDS_A}    ${command}
    Run Keyword    ${parts}[0]

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
