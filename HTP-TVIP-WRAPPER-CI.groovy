#!/usr/bin/env groovy
/*
This pipe coordinates the CIs for TVIP's variants.
Features:
* Uses the FORK-JOIN operation to trigger all required build jobs.
* Generates a melded report from individual child-job's reports.
* Determines the final verdict calculated from individual results.

Author: Angel Garcia

The following variables are currently unavailable inside a Pipeline script:
NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// Nodes
String metrics_node = util.metrics_node

// Git - telematics-cm
def cm_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Git - conti-tvip-vuc
def tvip_branch = params.GERRIT_BRANCH ? params.GERRIT_BRANCH : 'master'
def remote_tvip = 'buic-scm:p1/package/conti/conti-tvip-vuc'
// Metrics
def build_status = 'success'
def kw_build = '0'
def kw_issues = '-1'
def send_to = params.SEND_TO ? params.SEND_TO : '07_WW_MG_TP_INT,07_ww_mg_tp_automata'
def stash_name = 'build-properties'
def untracked_files = '0'

// Testing
def domain = 'TVIP'
def test_node = 'app && 9x28 && pipeline'
def test_stage_result = 'UNKNOWN'
def test_success_rate = 'null'
def test_suite = ''
def test_type = ''


// Declare variables at global level
def properties_file = "${env.JOB_BASE_NAME}.properties"
def previous_baseline = "${params.PREVIOUS_BASELINE}" ? "${params.PREVIOUS_BASELINE}" : ' '
def previous_tools_baseline = "${params.PREVIOUS_TOOLS_BASELINE}" ? "${params.PREVIOUS_TOOLS_BASELINE}" : ' '

/* Composed */
def is_master = params.CAS_BRANCH == null || "${params.CAS_BRANCH}" == "master"

/* Parser */
/* Disable unstable on warning parser,
 * If true, warning messages will avoid jenkins to do the verdict */
def unstableOnWarning = false
def job_results = 'success'

/* Set environment for all notes */
def env_list = [
/* From environment */
    "BUILD_LOG_URL=" + env.BUILD_URL,
    "BUILD_NUMBER=" + env.BUILD_NUMBER,
    "JENKINS_HOME=" + env.JENKINS_HOME,
    "JOB_BASE_NAME=" + env.JOB_BASE_NAME,
    "JOB_NAME=" + env.JOB_NAME,
/* From build parameters */
    "RELEASE_ID=" + params.RELEASE_ID,
/* From gerrit trigger*/
    "GERRIT_BRANCH=" + params.GERRIT_BRANCH,
    "GERRIT_CHANGE_ID=" + params.GERRIT_CHANGE_ID,
    "GERRIT_CHANGE_NUMBER=" + params.GERRIT_CHANGE_NUMBER,
    "GERRIT_CHANGE_OWNER_EMAIL=" + params.GERRIT_CHANGE_OWNER_EMAIL,
    "GERRIT_CHANGE_URL=" + params.GERRIT_CHANGE_URL,
    "GERRIT_PATCHSET_NUMBER=" + params.GERRIT_PATCHSET_NUMBER,
    "GERRIT_PATCHSET_REVISION=" + params.GERRIT_PATCHSET_REVISION,
    "GERRIT_PATCHSET_UPLOADER_EMAIL=" + params.GERRIT_PATCHSET_UPLOADER_EMAIL,
    "GERRIT_PROJECT=" + params.GERRIT_PROJECT,
    "GERRIT_REFSPEC=" + params.GERRIT_REFSPEC,
    "SEND_TO=" + params.GERRIT_CHANGE_OWNER_EMAIL + "," + params.GERRIT_PATCHSET_UPLOADER_EMAIL + "," + send_to,
    "SEND_TO_MAINTAINERS=" + send_to,
/* From script */
    "BUILD_STATUS=" + build_status,
    "DOMAIN=" + domain,
    "KW_BUILD=" + kw_build,
    "KW_ISSUES=" + kw_issues,
    "TEST_SUITE=" + test_suite,
    "TEST_TYPE=" + test_type,
    "UNTRACKED_FILES=" + untracked_files,
    "JOB_RESULTS=" + job_results,
]

/* As child jobs have no idea of the gerrit review, this info needs to be passed as params */
def gerrit_params =
[
    'GERRIT_BRANCH'                     : params.GERRIT_BRANCH,
    'GERRIT_CHANGE_ID'                  : params.GERRIT_CHANGE_ID,
    'GERRIT_CHANGE_NUMBER'              : params.GERRIT_CHANGE_NUMBER,
    'GERRIT_CHANGE_OWNER_EMAIL'         : params.GERRIT_CHANGE_OWNER_EMAIL,
    'GERRIT_CHANGE_URL'                 : params.GERRIT_CHANGE_URL,
    'GERRIT_PATCHSET_NUMBER'            : params.GERRIT_PATCHSET_NUMBER,
    'GERRIT_PATCHSET_REVISION'          : params.GERRIT_PATCHSET_REVISION,
    'GERRIT_PATCHSET_UPLOADER_EMAIL'    : params.GERRIT_PATCHSET_UPLOADER_EMAIL,
    'GERRIT_PROJECT'                    : params.GERRIT_PROJECT,
    'GERRIT_REFSPEC'                    : params.GERRIT_REFSPEC,
]

def common_params =
[
    'RELEASE_ID'    : 'Tvip_Vuc',
    'BUILD_NOTES'   : 'TVIP_VUC_RH850_PIPELINE',
    'SEND_TO'       : send_to,
]

common_params += gerrit_params

enabled_jobs =
[
    'TVIP_VUC_RH850_CI'           : [
                                        'BUILD_CONFIG'  : 'rh850',
                                        'MERGE_TARGET'  : 'power_amplifier'
                                    ] + common_params,
    'TVIP_VUC_RH850_GDCM_F1K_CI'  : [
                                        'BUILD_CONFIG'  : 'rh850_f1k',
                                        'MERGE_TARGET'  : 'power_amplifier_max20094_f1k'
                                    ] + common_params,
]

/* Global variables needed by parallel executions */
job_jenkins_path = [:]
executions = [:]
built_jobs = [:]

/* Main Execution */
node(metrics_node)
{
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    timestamps
    {
        deleteDir()
        env_list = update_list("WORKSPACE=${workspace}", env_list)
        checkout([$class: 'GitSCM', branches: [[name: "${cm_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])

        /***********************************************/
        stage_name = 'INIT'
        /***********************************************/
        stage("${stage_name}")
        {
            withEnv(env_list)
            {
                try {
                    sh("python3 ${checkout_to}/gerrit_patchset_validator.py ${GERRIT_CHANGE_ID} init ${GERRIT_PATCHSET_REVISION} tvip")
                    save_environment(workspace, properties_file, stash_name)
                    currentBuild.description = "${env.GERRIT_PROJECT} ${GERRIT_BRANCH}"
                } catch(err) {
                    echo err.toString()
                    env_list.add('BUILD_STATUS=failed')
                    currentBuild.result = 'FAILURE'
                } /* catch */
            } /* withEnv */
        } /* stage */

        /***********************************************/
        stage_name = 'CreateExecutions'
        /***********************************************/
        stage("${stage_name}")
        {
            if(currentBuild.result != 'FAILURE')
            {
                onHandlingException("Handling executions creation")
                {
                    for (job_name in enabled_jobs.keySet())
                    {
                        executions["${job_name}"] = create_execution("${checkout_to}", "${job_name}", enabled_jobs, built_jobs)
                    }
                } /* onHandlingException */
            } /* check currentBuild result */
        } /* stage */
    } /* timestamps */
} /* metrics_node */

/* There is an improvement here :D We do not hold executors for monitoring */
timestamps
{
    /***********************************************/
    stage_name = 'Triggers'
    /***********************************************/
    stage("${stage_name}")
    {
        if(currentBuild.result != 'FAILURE')
        {
            onHandlingException("Handling launching Jobs")
            {
                parallel executions
            } /* onHandlingException */
        } /* check currentBuild result */
    } /* stage */
} /* timestamps */

if(currentBuild.result != 'FAILURE')
{
    node(metrics_node)
    {
        workspace = util.get_workspace()
        checkout_to = "${workspace}/.launchers"
        timestamps
        {
            deleteDir() /* Start with a clean workspace to handle of artifacts */
            env_list = update_list("WORKSPACE=${workspace}", env_list)
            checkout([$class: 'GitSCM', branches: [[name: "${cm_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])

            /***********************************************/
            stage_name = 'CopyArtifacts'
            /***********************************************/
            stage("${stage_name}")
            {
                for (job_base_name in enabled_jobs.keySet())
                {
                    if(built_jobs && built_jobs["${job_base_name}"])
                    {
                        // Exception inside for try to copy available artifacts, needed for report
                        onHandlingException("Handling copying artifacts from ${job_base_name}"){
                            build_number = built_jobs["${job_base_name}"].number.toString()
                            copyArtifacts(projectName: "${job_base_name}", selector: specific(build_number));
                        }
                    } else {
                        echo "Error: An error occured launching ${job_base_name} marking build as FAILURE."
                        currentBuild.result = "FAILURE"
                    } /* check if built jobs */
                }
            } /* stage */

            /***********************************************/
            stage_name = 'Review'
            /***********************************************/
            stage("${stage_name}")
            {
                withEnv(env_list)
                {
                    enabled_jobs_str = enabled_jobs.keySet().join(',')
                    sh("python3 ${checkout_to}/gerrit_patchset_validator_melded.py ${env.GERRIT_CHANGE_ID} ${env.GERRIT_PATCHSET_REVISION} ${enabled_jobs_str}")
                    save_environment(workspace, properties_file, stash_name)
                    env_list = update_environment(stash_name, properties_file, env_list)
                    if(search_in_list("JOB_RESULTS=failed", env_list))
                    {
                        currentBuild.result = 'FAILURE'
                    }
                } /* withEnv */
            } /* stage */
        } /* timestamps */
    } /* metrics_node */
} /* check currentBuild result */

/* End Main Execution */


/*
 * Method definition
 */
def update_list(String element, List env_list)
{
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    List env_list_clone = []

    def found = false
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list)
    {
        def env_key = env.tokenize('=').getAt(0)
        def env_value = env.tokenize('=').getAt(1)

        if (!found && element_key == env_key )
        {
            found = true
            if(element_value != env_value)
            {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found ){
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */

def save_environment(String workspace, String properties_file, String stash_name)
{
    echo "save_environment ${properties_file} ${stash_name}"
    // This helps in case the workspace is different for the job
    // e.g: concurrent executions
    if(isUnix()){
        sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")
    } else {
        bat("if not exist ${properties_file} copy ${workspace}\\${properties_file}")
    }
    echo "stash includes: ${properties_file}, name: stash_name"
    stash includes: "${properties_file}", name: stash_name
} /* save_environment */

/*
 * Merges the env_list with the contents of the un-stashed properties file
 */
def update_environment(String stash_name, String properties_file, ArrayList env_list)
{
    /* is there a way to get the un-stashed files in a String/List? */
    unstash "${stash_name}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize()

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    /*
     * Update the values in the environment list with those present in the properties map
     */
    for (environment in env_list)
    {
        def environment_key = environment.tokenize('=').getAt(0)
        def environment_value = environment.tokenize('=').getAt(1)

        for (property in properties)
        {
            def property_key = property.tokenize('=').getAt(0)
            def property_value = property.tokenize('=').getAt(1)

            /* Check for null */
            property_value = property_value ? property_value : ' '

            if (environment_key == property_key && environment_value != property_value)
            {
                echo "INFO: overwriting property ${property_key}"
                echo "'${environment_value}' --> '${property_value}'"
                environment_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${environment_key}=${environment_value}")
    } /* for env_list */

    /*
     * Now that all values in the environment_list were updated against the properties stored in the stash
     * we shall continue with the new values present on the properties list but not on the environment
     */
    for (property in properties)
    {
        def exists = false
        def property_key = property.tokenize('=').getAt(0)
        def property_value = property.tokenize('=').getAt(1)

        /* Check for null */
        property_value = property_value ? property_value : ' '

        for (environment in env_list)
        {
            def environment_key = environment.tokenize('=').getAt(0)

            /* mark tag as already present */
            if (property_key == environment_key)
            {
                /* TODO: add a break */
                exists = true
            }
        } /* for env_list */

        if (!exists)
        {
            echo "INFO: adding new environment value ${property_key}"
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */

def search_in_list(String element, List env_list)
{
    for (env_elem in env_list)
    {
        if (element == env_elem)
        {
            return true
        }
    } /* for */

    return false
} /* search_in_list */

def onHandlingException(desc, Closure body) {
    echo "${desc}"
    try {
        body.call()
    }
    catch (hudson.AbortException e) {
        def m = e.message =~ /(?i)script returned exit code (\d+)/
        if (m) {
            def exitcode = m.group(1).toInteger()
            if (exitcode == 143) {
                echo "Error: Patchset was aborted by a new execution.";
            } else if (exitcode >= 128) {
                throw e;    //  killed because of abort, letting through
            } else {
                echo "Error: ${desc}: An error occured (${e}) marking build as FAILURE."
            }
            currentBuild.result = "FAILURE"
        // Skip non fatal errors to deliver Gerrit report with available info
        } else if(e.message.contains("Failed to copy artifacts")){
            echo "Unable to copy artifacts from ${job_base_name}"
            echo "Error: ${desc}: An error occured (${e}) marking build as UNSTABLE."
            currentBuild.result = "FAILURE"
        } else {
            throw e;    //  killed because of an unknown error
        }
    }
}

def create_execution(String checkout_to, String job_base_name, Map enabled_jobs=[:], built_jobs)
{
    /*
    * Create a jenkins job execution for parallel triggers
    */
    def List env_list = []

    /* Get the full Jenkins job_name */
    sh("python3 ${checkout_to}/jenkins_job_finder.py ${job_base_name} true")
    String properties_file = "${job_base_name}.properties"
    stash includes: "${properties_file}", name: job_base_name //Use job_base_name as stash
    env_list = update_environment(job_base_name, properties_file, [])
    withEnv(env_list){
        job_jenkins_path["${job_base_name}"] = env."${job_base_name}"
    }

    //.properties is only used here as bridge to save job_jenkins_path
    sh("[ -f ${properties_file} ] && rm ${properties_file}")

    List params_list = []
    for( parameters in enabled_jobs["${job_base_name}"] ){
        params_list.add([$class: 'StringParameterValue', name: "${parameters.getKey()}", value: "${parameters.getValue()}"])
    }

    def cmd = {
        println("Starting " + job_base_name)
        /* explicit 'wait: true' to wait until all launched Jobs finish
         * explicit 'propagate: false' to not mark parent as failed on child Jobs failure.
         */
        built_jobs[job_base_name] = build(
            job: job_jenkins_path[job_base_name],
            wait: true, propagate: false,
            parameters: params_list)
        println("Ending " + job_base_name)
    }
    return cmd
}
