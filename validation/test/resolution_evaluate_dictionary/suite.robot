*** Settings ***
Library          Collections
Variables        table.yaml

*** Test Cases ***
E1 Unknown Inline Value In Dict Comprehension
    ${day}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    ${all}    Evaluate    {k.replace('DATE_TOKEN', '${day}'): v for k, v in $CMDS_A.items()}
    ${parts}    Get From Dictionary    ${all}    cmd-a
    Run Keyword    ${parts}[0]

E2 Nested List Comprehension With Isinstance
    ${day}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    ${all}    Evaluate    {k: [s.replace('DATE_TOKEN', '${day}') if isinstance(s, str) else s for s in v] for k, v in $CMDS_A.items()}
    ${parts}    Get From Dictionary    ${all}    cmd-a
    Run Keyword    ${parts}[0]

E3 Literal Inline Value In Nested Comprehension
    ${all}    Evaluate    {k: [s.replace('DATE_TOKEN', 'x') if isinstance(s, str) else s for s in v] for k, v in $CMDS_A.items()}
    ${parts}    Get From Dictionary    ${all}    cmd-a
    Run Keyword    ${parts}[0]

E4 Unknown Value In The Name Control
    ${day}    Evaluate    datetime.date.today().isoformat()    modules=datetime
    ${all}    Evaluate    {k: [s.replace('Keyword', '${day}') if isinstance(s, str) else s for s in v] for k, v in $CMDS_A.items()}
    ${parts}    Get From Dictionary    ${all}    cmd-a
    Run Keyword    ${parts}[0]


*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
