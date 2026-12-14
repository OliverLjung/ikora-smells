*** Settings ***
Library          Collections
Variables        table.yaml

*** Test Cases ***
M1 Merge And Comprehension In One Evaluate
    ${day}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    ${all}    Evaluate    {k.replace('DATE_TOKEN', '${day}'): v for k, v in {**$CMDS_A, **$CMDS_B}.items()}
    ${parts}    Get From Dictionary    ${all}    cmd-b
    Run Keyword    ${parts}[0]

M2 Merge Result Feeds A Second Evaluate
    ${day}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    ${merged}    Evaluate    {**$CMDS_A, **$CMDS_B}
    ${all}    Evaluate    {k.replace('DATE_TOKEN', '${day}'): v for k, v in $merged.items()}
    ${parts}    Get From Dictionary    ${all}    cmd-a
    Run Keyword    ${parts}[0]

M3 Merge Then Literal Replacement Control
    ${merged}    Evaluate    {**$CMDS_A, **$CMDS_B}
    ${all}    Evaluate    {k.replace('DATE_TOKEN', 'x'): v for k, v in $merged.items()}
    ${parts}    Get From Dictionary    ${all}    cmd-a
    Run Keyword    ${parts}[0]


*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
