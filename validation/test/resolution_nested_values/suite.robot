*** Settings ***
Library          Collections
Library          stub_lib.py
Resource         helpers.resource

*** Test Cases ***
N01 Evaluate Get On Unknown Argument Before Loop Item Call
    ${opts}    Stub Options
    Call Per Color    ${opts}

N01a Evaluate Get On Unknown Dict In Loop Over Created Dicts
    ${opts}    Stub Options
    ${one}    Create Dictionary    kind=Red
    ${two}    Create Dictionary    kind=Blue
    ${all}    Create List    ${one}    ${two}
    FOR    ${entry}    IN    @{all}
        ${v}    Evaluate    $opts.get('x', '')
        Run Keyword    Step ${entry}[kind]
    END

N01b Evaluate Get On Unknown Dict Then Method Call Name In Branch
    ${opts}    Stub Options
    FOR    ${raw}    IN    pre_Red    pre_Green
        ${v}    Evaluate    $opts.get('${raw}')
        IF    True
            Run Keyword    Step ${raw.replace('pre_', '')}
        END
    END
