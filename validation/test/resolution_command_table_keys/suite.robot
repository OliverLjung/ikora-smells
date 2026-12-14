*** Settings ***
Library      Collections
Library      String
Variables    cmds.yaml

*** Test Cases ***
B0 Literal Key Guard
    Run Cmd    cmd-a

B0b Literal Name List Guard
    FOR    ${op}    IN    @{GROUP_ONE}
        IF    "${op}[0]" == "CLI"
            Run Cmd    ${op}[1]
        END
    END

B1 Unknown Key Known Table
    Run Cmd    ${UNKNOWN}

B2 Dynamic List Name Literal
    ${name}    Set Variable    GROUP_ONE
    FOR    ${op}    IN    @{${name}}
        IF    "${op}[0]" == "CLI"
            Run Cmd    ${op}[1]
        END
    END

B3 Dynamic List Name From Loop
    FOR    ${group}    IN    @{GROUPS}
        FOR    ${op}    IN    @{${group}}
            IF    "${op}[0]" == "CLI"
                Run Cmd    ${op}[1]
            END
        END
    END

B5a Inline Merge Comprehension Only
    ${all}    Evaluate    {k: v for k, v in {**$CMDS_A, **$CMDS_B}.items()}
    ${parts}    Get From Dictionary    ${all}    cmd-a
    Run Keyword    ${parts}[0]

B5b Slice Args Only
    ${parts}    Get From Dictionary    ${CMDS_A}    cmd-a
    ${kw}    Set Variable    ${parts}[0]
    ${args}    Evaluate    $parts[1:]
    Run Keyword    ${kw}    @{args}

*** Keywords ***
Run Cmd
    [Arguments]    ${command}
    ${all}    Evaluate    {**$CMDS_A, **$CMDS_B}
    ${parts}    Get From Dictionary    ${all}    ${command}
    ${kw}    Set Variable    ${parts}[0]
    Run Keyword    ${kw}

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
