*** Keywords ***
Dispatch Titled
    [Arguments]    ${value}
    ${x}    Evaluate    $value.title()
    Run Keyword    ${x}
Dispatch Dictionary Method
    ${x}    Evaluate    {'a': 'Target One'}.get('a')
    Run Keyword    ${x}
Dispatch Inline Expression
    Run Keyword    ${{'Target ' + 'One'}}
