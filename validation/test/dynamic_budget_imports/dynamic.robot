*** Test Cases ***
Python Map Join
    ${target}    Evaluate    ''.join(map(chr, [65,99,116,117,97,108,32,75,101,121,119,111,114,100]))
    Run Keyword    ${target}
Python Path Name
    ${target}    Evaluate    __import__('pathlib').PurePath('folder/Actual Keyword').name
    Run Keyword    ${target}
Literal Target Control
    ${target}    Set Variable    Actual Keyword
    Run Keyword    ${target}
*** Keywords ***
Actual Keyword
    No Operation
