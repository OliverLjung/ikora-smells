*** Settings ***
Resource    ${paths}[first]
*** Variables ***
&{paths}    first=../../../shared assets/res files/keywords.resource
*** Test Cases ***
18_table_dict_index
    Shared Action
