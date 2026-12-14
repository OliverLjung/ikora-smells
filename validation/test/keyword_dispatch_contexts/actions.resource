*** Keywords ***
Go Action
    No Operation

Resource Target
    [Arguments]    ${route}
    ${value}=    Evaluate    ''.join(chr(n) for n in $PARTS)
    RETURN    ${value}

Execute route ${name}
    ${target}=    Evaluate    ''.join(map(chr, $PARTS))
    Run Keyword    ${target}
